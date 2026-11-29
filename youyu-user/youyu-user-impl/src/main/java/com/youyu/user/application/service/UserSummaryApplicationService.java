package com.youyu.user.application.service;

import com.alibaba.fastjson2.JSON;
import com.youyu.common.util.CollectionUtil;
import com.youyu.framework.cache.redis.RedisUtil;
import com.youyu.user.api.dto.UserSummaryVO;
import com.youyu.user.domain.model.UserProfile;
import com.youyu.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 用户摘要查询（供其他服务列表页批量回填用户名 / 昵称 / 头像）。
 * <p>
 * <b>缓存策略：Redis + DB</b>。用户数据量大，不在每个实例各存一份 JVM 缓存；
 * Redis 是共享的，用户资料更新时直接 DEL 即可全局生效，不需要广播。
 * 固定 TTL 只做兜底；用户 ID 分散写入，过期时刻天然错开，不需要额外抖动。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserSummaryApplicationService {

    /** 缓存 key 前缀，带版本号便于结构升级。 */
    public static final String CACHE_PREFIX = "user:summary:v1:";

    private static final Duration CACHE_TTL = Duration.ofMinutes(30);

    /** 超过该数量直接查库：批量/导出场景避免大 key 和 mget 放大。 */
    private static final int CACHE_MAX_IDS = 200;

    /** 单次 IN 查询上限，避免超长 SQL。 */
    private static final int DB_BATCH_SIZE = 500;

    private final UserProfileRepository userProfileRepository;

    /**
     * 批量查询用户摘要，按入参顺序返回命中的结果（查不到的 id 缺席）。
     */
    public List<UserSummaryVO> findSummaries(Collection<Long> identityIds) {
        if (identityIds == null || identityIds.isEmpty()) {
            return List.of();
        }
        Set<Long> distinct = new LinkedHashSet<>();
        for (Long id : identityIds) {
            if (id != null) {
                distinct.add(id);
            }
        }
        if (distinct.isEmpty()) {
            return List.of();
        }
        List<Long> ids = new ArrayList<>(distinct);
        if (ids.size() > CACHE_MAX_IDS) {
            return loadFromDb(ids);
        }

        Map<Long, UserSummaryVO> hit = new LinkedHashMap<>();
        List<Long> missIds = new ArrayList<>();
        List<String> keys = CollectionUtil.toList(ids, id -> CACHE_PREFIX + id);
        List<String> cached = RedisUtil.opsForValue().multiGet(keys);
        for (int i = 0; i < ids.size(); i++) {
            String json = cached == null ? null : cached.get(i);
            UserSummaryVO vo = json == null ? null : JSON.parseObject(json, UserSummaryVO.class);
            if (vo == null) {
                missIds.add(ids.get(i));
            } else {
                hit.put(ids.get(i), vo);
            }
        }
        if (!missIds.isEmpty()) {
            for (UserSummaryVO vo : loadFromDb(missIds)) {
                RedisUtil.opsForValue().set(CACHE_PREFIX + vo.getId(), JSON.toJSONString(vo), CACHE_TTL);
                hit.put(vo.getId(), vo);
            }
        }
        List<UserSummaryVO> ordered = new ArrayList<>(hit.size());
        for (Long id : ids) {
            UserSummaryVO vo = hit.get(id);
            if (vo != null) {
                ordered.add(vo);
            }
        }
        return ordered;
    }

    /**
     * 用户资料变更后清除摘要缓存（Redis 共享，一次删除对所有实例生效）。
     */
    public void evict(Long identityId) {
        if (identityId == null) {
            return;
        }
        RedisUtil.template().delete(CACHE_PREFIX + identityId);
    }

    private List<UserSummaryVO> loadFromDb(List<Long> ids) {
        List<UserSummaryVO> result = new ArrayList<>(ids.size());
        for (int i = 0; i < ids.size(); i += DB_BATCH_SIZE) {
            List<Long> batch = ids.subList(i, Math.min(i + DB_BATCH_SIZE, ids.size()));
            for (UserProfile profile : userProfileRepository.findByIdentityIds(batch)) {
                result.add(toSummary(profile));
            }
        }
        return result;
    }

    private UserSummaryVO toSummary(UserProfile profile) {
        UserSummaryVO vo = new UserSummaryVO();
        vo.setId(profile.getIdentityId());
        vo.setUsername(profile.getUsername());
        vo.setNickname(profile.getNickname());
        vo.setAvatar(profile.getAvatar());
        vo.setGender(profile.getGender());
        return vo;
    }
}

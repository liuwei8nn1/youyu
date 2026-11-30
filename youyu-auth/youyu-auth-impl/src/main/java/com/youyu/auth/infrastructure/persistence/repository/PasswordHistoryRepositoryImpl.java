package com.youyu.auth.infrastructure.persistence.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

import com.youyu.auth.domain.repository.PasswordHistoryRepository;
import com.youyu.auth.infrastructure.persistence.entity.PasswordHistoryDO;
import com.youyu.auth.infrastructure.persistence.mapper.PasswordHistoryMapper;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Repository;

/**
 * 密码历史仓储实现
 */
@Repository
public class PasswordHistoryRepositoryImpl implements PasswordHistoryRepository {

    @Resource
    private PasswordHistoryMapper passwordHistoryMapper;

    @Override
    public void save(Long identityId, String encodedPassword) {
        PasswordHistoryDO entity = new PasswordHistoryDO();
        entity.setIdentityId(identityId);
        entity.setPassword(encodedPassword);
        entity.setCreateTime(LocalDateTime.now());
        passwordHistoryMapper.insert(entity);
    }

    @Override
    public List<String> findRecent(Long identityId, int limit) {
        SmartQueryWrapper<PasswordHistoryDO> wrapper = new SmartQueryWrapper<PasswordHistoryDO>()
                .eq(PasswordHistoryDO.IDENTITY_ID, identityId)
                .orderByDesc(PasswordHistoryDO.CREATE_TIME)
                .orderByDesc(PasswordHistoryDO.ID)
                .last("LIMIT " + Math.max(limit, 0));
        return passwordHistoryMapper.selectList(wrapper).stream()
                .map(PasswordHistoryDO::getPassword)
                .collect(Collectors.toList());
    }

    @Override
    public void deleteBeyond(Long identityId, int keep) {
        List<PasswordHistoryDO> all = passwordHistoryMapper.selectList(
                new SmartQueryWrapper<PasswordHistoryDO>()
                        .eq(PasswordHistoryDO.IDENTITY_ID, identityId)
                        .orderByDesc(PasswordHistoryDO.CREATE_TIME)
                        .orderByDesc(PasswordHistoryDO.ID));
        if (all.size() <= keep) {
            return;
        }
        for (PasswordHistoryDO old : all.subList(keep, all.size())) {
            passwordHistoryMapper.deleteById(old.getId());
        }
    }
}

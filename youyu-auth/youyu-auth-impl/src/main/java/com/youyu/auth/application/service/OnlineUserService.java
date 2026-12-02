package com.youyu.auth.application.service;

import java.util.List;
import java.util.Map;
import java.util.function.Function;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.youyu.auth.domain.model.UserDevice;
import com.youyu.auth.domain.model.UserIdentity;
import com.youyu.auth.domain.repository.UserDeviceRepository;
import com.youyu.auth.domain.repository.UserIdentityRepository;
import com.youyu.auth.infrastructure.persistence.redis.AuthRedisService;
import com.youyu.auth.interfaces.vo.OnlineUserVO;
import com.youyu.auth.interfaces.vo.PresenceVO;
import com.youyu.common.enums.TerminalType;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 在线用户管理（管理端）
 * <p>
 * <b>口径</b>：一行 = 一个「已登录设备」（{@code yy_user_device.status = 1}），
 * 不是「在线用户」。原因是一个员工可能同时开着浏览器和 App，合并展示会让人无从强制下线。
 * <p>
 * 「活跃」另算：{@code user:presence:*} 由 Token 刷新维护（15 分钟窗口），
 * 关掉浏览器后设备状态仍是 1，但 presence 会过期 —— 页面上「活跃」列就是它。
 * 所以「已登录」与「活跃」不是一回事，文档里不要混着说。
 */
@Slf4j
@Service
public class OnlineUserService {

    @Resource
    private UserDeviceRepository userDeviceRepository;
    @Resource
    private UserIdentityRepository userIdentityRepository;
    @Resource
    private AuthRedisService authRedisService;
    @Resource
    private DeviceManagementService deviceManagementService;

    /**
     * 分页查询已登录设备
     *
     * @param page       分页参数
     * @param keyword    用户名模糊匹配，为空表示不过滤
     * @param clientType 终端筛选：细类 code（{@code WEB_PC}）或大类 code（{@code WEB}），为空不过滤
     */
    public boolean isUserOnline(Long userId, Integer userType) {
        return authRedisService.isUserOnline(userId, userType);
    }

    public Long getLastActiveTime(Long userId, Integer userType) {
        return authRedisService.getLastActiveTime(userId, userType);
    }

    public PresenceVO getPresenceInfo(Long userId, Integer userType) {
        AuthRedisService.PresenceInfo info = authRedisService.getLastActiveInfo(userId, userType);
        if (info == null) {
            return null;
        }
        return PresenceVO.builder()
                .deviceId(info.getDeviceId())
                .timestamp(info.getTimestamp())
                .build();
    }

    public Page<OnlineUserVO> list(Page<?> page, String keyword, String clientType) {
        List<Long> identityIds = null;
        if (keyword != null && !keyword.isBlank()) {
            identityIds = userIdentityRepository.findIdsByUsernameLike(keyword);
            // 没有匹配到任何账号：直接返回空页，不能退化成「不限」
            if (identityIds.isEmpty()) {
                return new Page<>(page.getCurrent(), page.getSize(), 0);
            }
        }

        // 终端筛选：传了但解析不出来（拼错/已下线的大类）时按「无匹配」处理，
        // 不能退化成「不过滤」——否则筛选条件会被静默忽略
        List<String> clientTypes = null;
        if (clientType != null && !clientType.isBlank()) {
            clientTypes = TerminalType.resolveFilter(clientType);
            if (clientTypes.isEmpty()) {
                return new Page<>(page.getCurrent(), page.getSize(), 0);
            }
        }

        Page<UserDevice> devicePage = userDeviceRepository.findOnlinePage(page, identityIds, null, clientTypes);
        if (devicePage.getRecords().isEmpty()) {
            return new Page<>(page.getCurrent(), page.getSize(), devicePage.getTotal());
        }

        List<Long> identityIdList = devicePage.getRecords().stream()
                .map(UserDevice::getIdentityId)
                .distinct()
                .toList();
        Map<Long, UserIdentity> identityMap = userIdentityRepository.findByIds(identityIdList).stream()
                .collect(java.util.stream.Collectors.toMap(UserIdentity::getId, Function.identity()));

        Page<OnlineUserVO> result = new Page<>(devicePage.getCurrent(), devicePage.getSize(), devicePage.getTotal());
        result.setRecords(devicePage.getRecords().stream()
                .map(device -> toVO(device, identityMap.get(device.getIdentityId())))
                .toList());
        return result;
    }

    /**
     * 强制某个设备下线（管理端）
     * <p>
     * 设备踢出后如果该用户已无其他在线设备，一并清掉 presence，
     * 否则在线列表里会残留一个「活跃」的僵尸用户。
     */
    @Transactional
    public void kick(Long identityId, Integer userType, Long deviceId) {
        deviceManagementService.kickDevice(identityId, userType, deviceId);
        if (userDeviceRepository.findOnlineByIdentityId(identityId).isEmpty()) {
            authRedisService.clearPresence(identityId, userType);
        }
        log.info("管理端强制下线，identityId: {}, deviceId: {}", identityId, deviceId);
    }

    private OnlineUserVO toVO(UserDevice device, UserIdentity identity) {
        Long identityId = device.getIdentityId();
        Integer userType = identity != null ? identity.getUserType() : null;
        Long lastActive = userType != null ? authRedisService.getLastActiveTime(identityId, userType) : null;
        return OnlineUserVO.builder()
                .identityId(String.valueOf(identityId))
                .userId(identity != null && identity.getUserId() != null
                        ? String.valueOf(identity.getUserId()) : null)
                .username(identity != null ? identity.getUsername() : null)
                .userType(userType)
                .deviceId(device.getId() != null ? String.valueOf(device.getId()) : null)
                .deviceName(device.getDeviceName())
                .clientType(device.getClientType())
                .os(device.getOs())
                .browser(device.getBrowser())
                .ip(device.getIp())
                .userAgent(device.getUserAgent())
                .loginTime(device.getLoginTime())
                .lastActiveTime(lastActive)
                .online(lastActive != null)
                .build();
    }
}

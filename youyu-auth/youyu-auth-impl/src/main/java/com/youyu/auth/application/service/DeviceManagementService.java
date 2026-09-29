package com.youyu.auth.application.service;

import com.youyu.auth.domain.model.UserDevice;
import com.youyu.auth.domain.repository.UserDeviceRepository;
import com.youyu.auth.infrastructure.persistence.redis.AuthRedisService;
import com.youyu.auth.interfaces.converter.DeviceInfoConverter;
import com.youyu.auth.interfaces.vo.DeviceInfoVO;
import com.youyu.common.util.CollectionUtil;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 设备管理应用服务
 */
@Slf4j
@Service
public class DeviceManagementService {

    @Resource
    private UserDeviceRepository userDeviceRepository;
    @Resource
    private AuthRedisService authRedisService;

    /**
     * 获取当前用户所有在线设备列表
     *
     * @param identityId 用户身份ID
     * @return 设备列表
     */
    public List<DeviceInfoVO> getOnlineDevices(Long identityId, Integer userType) {
        log.info("获取在线设备列表，identityId: {}", identityId);

        // 查询数据库中状态为在线的设备
        List<UserDevice> devices = userDeviceRepository.findOnlineByIdentityId(identityId);

        // 过滤出 Redis 中也存在的设备（真正在线）- 使用 deviceId（Long类型）
        return CollectionUtil.filterAndMap(devices, device -> authRedisService.isDeviceOnline(identityId, userType, device.getId()), DeviceInfoConverter.INSTANCE::toVO);
    }

    /**
     * 踢出指定设备
     *
     * @param identityId 用户身份ID
     * @param targetDeviceId 目标设备ID（UserDevice表的id，Long类型）
     */
    @Transactional
    public void kickDevice(Long identityId, Integer userType, Long targetDeviceId) {
        log.info("踢出设备，identityId: {}, targetDeviceId: {}", identityId, targetDeviceId);

        // 1. 删除 Redis key - 使用 deviceId（Long类型）
        authRedisService.markDeviceOffline(identityId,userType,  targetDeviceId);

        // 2. 更新数据库设备状态 - 使用 deviceId（Long类型）
        userDeviceRepository.markOffline(identityId, userType, targetDeviceId);

        log.info("设备踢出成功，identityId: {}, targetDeviceId: {}", identityId, targetDeviceId);
    }
}
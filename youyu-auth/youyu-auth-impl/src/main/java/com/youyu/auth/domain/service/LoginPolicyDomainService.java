package com.youyu.auth.domain.service;

import com.youyu.auth.domain.model.UserDevice;
import com.youyu.common.util.CollectionUtil;

import java.util.Collections;
import java.util.List;

/**
 * 登录策略领域服务
 * <p>
 * 负责登录时的设备踢出策略——这是一个纯粹的<b>业务规则</b>，不涉及 Redis/数据库等基础设施。
 * 应用层负责查询在线设备、传入当前设备ID和登录模式，领域服务只做"哪些设备该被踢"的决策。
 *
 * @author LiuWei
 * @since 2026/9/29
 */
public class LoginPolicyDomainService {

    /**
     * 登录模式
     */
    public enum LoginMode {
        MULTI,   // 无限制多端登录
        SINGLE,  // 唯一登录，新登录踢旧登录
        MAX      // 最多同时登录 n 端
    }

    /**
     * 根据登录模式，决定需要踢出的设备列表
     *
     * @param onlineDevices        当前所有在线设备（按登录时间排序）
     * @param currentDeviceUniqueId 当前登录设备的唯一标识
     * @param mode                 登录模式
     * @param maxDevices           MAX 模式下的最大设备数（其他模式忽略）
     * @return 需要踢出的设备 ID 列表
     */
    public List<Long> determineDevicesToKick(List<UserDevice> onlineDevices,
                                              String currentDeviceUniqueId,
                                              LoginMode mode,
                                              int maxDevices) {
        // 找到当前设备
        UserDevice currDevice = CollectionUtil.findFirst(onlineDevices,
                d -> d.getDeviceUniqueId().equals(currentDeviceUniqueId));

        // 排除当前设备后的其他在线设备
        List<UserDevice> otherDevices = CollectionUtil.filter(onlineDevices,
                d -> !d.getDeviceUniqueId().equals(currentDeviceUniqueId));

        return switch (mode) {
            case SINGLE ->
                // 唯一登录：踢出所有其他设备
                    CollectionUtil.toList(otherDevices, UserDevice::getId);

            case MAX -> {
                int currentCount = currDevice != null ? 1 : 0;
                int availableSlots = maxDevices - currentCount;

                if (otherDevices.size() <= availableSlots) {
                    // 未达到上限，不需要踢出
                    yield Collections.emptyList();
                }
                // 超出限制，踢出最旧的设备（查询时已按登录时间排序）
                yield CollectionUtil.toList(
                        otherDevices.subList(availableSlots, otherDevices.size()),
                        UserDevice::getId
                );
            }

            case MULTI -> Collections.emptyList();
        };
    }
}
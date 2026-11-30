package com.youyu.auth.infrastructure.persistence.converter;

import com.youyu.auth.domain.model.LoginLog;
import com.youyu.auth.infrastructure.persistence.entity.LoginLogDO;

/**
 * 登录日志转换器
 */
public class LoginLogConverter {

    private LoginLogConverter() {
    }

    /**
     * 领域对象转实体
     */
    public static LoginLogDO toDO(LoginLog log) {
        if (log == null) {
            return null;
        }
        LoginLogDO entity = new LoginLogDO();
        entity.setId(log.getId());
        entity.setIdentityId(log.getIdentityId());
        entity.setUserId(log.getUserId());
        entity.setUsername(log.getUsername());
        entity.setUserType(log.getUserType());
        entity.setLoginType(log.getLoginType());
        entity.setClientType(log.getClientType());
        entity.setSuccess(log.getSuccess());
        entity.setFailReason(log.getFailReason());
        entity.setIp(log.getIp());
        entity.setUserAgent(log.getUserAgent());
        entity.setDeviceUniqueId(log.getDeviceUniqueId());
        entity.setLoginTime(log.getLoginTime());
        return entity;
    }

    /**
     * 实体转领域对象
     */
    public static LoginLog toDomain(LoginLogDO entity) {
        if (entity == null) {
            return null;
        }
        return LoginLog.restore(
                entity.getId(),
                entity.getIdentityId(),
                entity.getUserId(),
                entity.getUsername(),
                entity.getUserType(),
                entity.getLoginType(),
                entity.getClientType(),
                entity.getSuccess(),
                entity.getFailReason(),
                entity.getIp(),
                entity.getUserAgent(),
                entity.getDeviceUniqueId(),
                entity.getLoginTime()
        );
    }
}

package com.youyu.auth.infrastructure.persistence.converter;

import com.youyu.auth.domain.model.UserIdentity;
import com.youyu.auth.infrastructure.persistence.entity.UserIdentityDO;

/**
 * 用户身份转换器 - 手动实现以避免MapStruct访问权限问题
 */
public class UserIdentityConverter {
    
    private static final UserIdentityConverter INSTANCE = new UserIdentityConverter();
    
    public static UserIdentityConverter getInstance() {
        return INSTANCE;
    }
    
    /**
     * DO转领域模型
     */
    public UserIdentity toDomain(UserIdentityDO userIdentityDO) {
        if (userIdentityDO == null) {
            return null;
        }
        
        return UserIdentity.restore(
                userIdentityDO.getId(),
                userIdentityDO.getUserId(),
                userIdentityDO.getUsername(),
                userIdentityDO.getPassword(),
                userIdentityDO.getUserType(),
                userIdentityDO.getMerchantId(),
                userIdentityDO.getEnabled(),
                userIdentityDO.getMustChangePassword(),
                userIdentityDO.getCreateTime(),
                userIdentityDO.getUpdateTime()
        );
    }
    
    /**
     * 领域模型转DO
     */
    public UserIdentityDO toDO(UserIdentity userIdentity) {
        if (userIdentity == null) {
            return null;
        }
        
        UserIdentityDO userIdentityDO = new UserIdentityDO();
        userIdentityDO.setId(userIdentity.getId());
        userIdentityDO.setUserId(userIdentity.getUserId());
        userIdentityDO.setUsername(userIdentity.getUsername());
        userIdentityDO.setPassword(userIdentity.getPassword());
        userIdentityDO.setUserType(userIdentity.getUserType());
        userIdentityDO.setMerchantId(userIdentity.getMerchantId());
        userIdentityDO.setEnabled(userIdentity.getEnabled());
        userIdentityDO.setMustChangePassword(userIdentity.getMustChangePassword());
        userIdentityDO.setCreateTime(userIdentity.getCreateTime());
        userIdentityDO.setUpdateTime(userIdentity.getUpdateTime());
        
        return userIdentityDO;
    }
}

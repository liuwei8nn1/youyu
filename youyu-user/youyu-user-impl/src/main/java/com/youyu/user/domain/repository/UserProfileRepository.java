package com.youyu.user.domain.repository;

import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.user.domain.query.UserQuery;
import com.youyu.user.domain.model.UserProfile;
import org.jspecify.annotations.Nullable;

/**
 * 用户资料仓储接口
 */
public interface UserProfileRepository {

    /**
     * 保存用户资料
     */
    void save(UserProfile userProfile);

    /**
     * 根据用户身份ID查询，不存在返回 null
     */
    @Nullable
    UserProfile findByIdentityId(Long identityId);

    /**
     * 根据ID查询(别名方法,与findByIdentityId相同)
     */
    @Nullable
    default UserProfile findById(Long identityId) {
        return findByIdentityId(identityId);
    }

    /**
     * 根据用户名查询，不存在返回 null
     */
    @Nullable
    UserProfile findByUsername(String username);

    /**
     * 根据手机号查询，不存在返回 null
     */
    @Nullable
    UserProfile findByPhone(String phone);

    /**
     * 根据邮箱查询，不存在返回 null
     */
    @Nullable
    UserProfile findByEmail(String email);

    /**
     * 根据身份ID删除（逻辑删除）
     */
    void removeByIdentityId(Long identityId);

    /**
     * 更新用户资料
     */
    void update(UserProfile userProfile);

    Page<UserProfile> list(Page<Object> page, UserQuery userQuery);

    /**
     * 按条件统计总数（导出 dataProvider 的 count 用）。
     */
    long count(UserQuery userQuery);

}

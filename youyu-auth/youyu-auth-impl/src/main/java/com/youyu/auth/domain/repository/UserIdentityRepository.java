package com.youyu.auth.domain.repository;

import com.youyu.auth.domain.model.UserIdentity;

import java.util.List;
import java.util.Optional;

/**
 * 用户身份仓储接口
 */
public interface UserIdentityRepository {
    
    /**
     * 保存用户身份
     */
    void save(UserIdentity userIdentity);
    
    /**
     * 更新用户身份
     */
    void update(UserIdentity userIdentity);
    
    /**
     * 根据ID查询
     */
    Optional<UserIdentity> findById(Long id);

    /**
     * 根据用户ID和用户类型查询
     */
    Optional<UserIdentity> findByUserIdAndType(Long id, Integer userType);
    
    /**
     * 删除用户身份
     */
    void delete(Long id);

    /**
     * 检查用户名是否存在
     */
    boolean existsByUsername(String username, Integer userType);

    /**
     * 根据用户名和用户类型查询
     */
    Optional<UserIdentity> findByUsernameAndType(String username, Integer userType);

    /**
     * 批量按ID查询（在线用户列表回填用户名，避免 N+1）
     */
    List<UserIdentity> findByIds(List<Long> ids);

    /**
     * 按用户名模糊查询ID（在线用户列表按账号过滤）
     */
    List<Long> findIdsByUsernameLike(String keyword);

    /**
     * 查询某商户下的全部员工身份（改商户功能上限后批量失效权限缓存用）
     *
     * @param merchantId 商户ID（正整数）
     * @param userType   用户类型，通常传员工
     */
    List<UserIdentity> findByMerchantId(Long merchantId, Integer userType);
}

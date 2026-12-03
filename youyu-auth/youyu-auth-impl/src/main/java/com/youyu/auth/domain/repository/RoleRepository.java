package com.youyu.auth.domain.repository;

import java.util.List;
import java.util.Optional;

import com.youyu.auth.domain.model.Role;
import com.youyu.common.context.UserType;
import com.youyu.framework.datasource.mybatis.Page;

/**
 * 角色仓储接口
 * <p>
 * 角色是租户私有数据，所有列表/编码类查询都<b>显式带 merchantId</b>：
 * 仓储不做「按当前登录者隐式过滤」，因为同一进程里既有登录请求（权限加载）
 * 又有内部 Feign 调用（无登录上下文），隐式过滤会把后者打成异常。
 * 归属校验由应用层拿着 {@code role.getMerchantId()} 判断，判据唯一。
 */
public interface RoleRepository {

    /**
     * 更新角色
     */
    int update(Role role);

    /**
     * 保存角色
     */
    Long save(Role role);

    /**
     * 根据ID查询角色
     */
    Optional<Role> findById(Long id);

    /**
     * 批量根据ID查询角色（避免N+1）
     *
     * @param ids 角色ID列表
     */
    List<Role> findByIds(List<Long> ids);

    /**
     * 按「商户 + 角色编码」查询角色
     *
     * @param merchantId 所属商户ID，0 表示平台
     * @param roleCode   角色编码
     */
    Optional<Role> findByRoleCode(Long merchantId, String roleCode);

    /**
     * 查询指定商户下的全部角色
     *
     * @param merchantId 所属商户ID，0 表示平台
     */
    List<Role> listAll(Long merchantId);

    /**
     * 删除角色
     */
    boolean removeById(Long id);

    /**
     * 检查同一商户下角色编码是否存在
     *
     * @param merchantId 所属商户ID，0 表示平台
     * @param roleCode   角色编码
     */
    boolean existsByRoleCode(Long merchantId, String roleCode);

    /**
     * 按「商户 + 用户类型」查询角色
     *
     * @param userType   用户类型值
     * @param merchantId 所属商户ID，0 表示平台
     * @see UserType
     */
    List<Role> findByUserType(Integer userType, Long merchantId);

    /**
     * 分页查询角色
     *
     * @param page       MyBatis-Plus 分页对象
     * @param userType   用户类型（可选）
     * @param merchantId 所属商户ID，0 表示平台
     */
    Page<Role> findPage(Page<?> page, Integer userType, Long merchantId);

    /**
     * 检查角色是否被使用(有用户关联)
     */
    boolean isUsedByUsers(Long roleId);
}

package com.youyu.user.domain.repository;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.youyu.user.domain.model.Employee;
import com.youyu.user.infrastructure.persistence.entity.EmployeeDO;

import java.util.List;
import java.util.Optional;

/**
 * 企业员工资料仓储接口
 */
public interface EmployeeRepository {
    /**
     * 保存企业员工资料
     */
    Long save(Employee employee);

    /**
     * 更新企业员工资料
     */
    void update(Employee employee);

    /**
     * 根据ID查询
     */
    Optional<Employee> findById(Long id);

    /**
     * 根据身份ID查询（{@code yy_user_identity.id}）
     */
    Optional<Employee> findByIdentityId(Long identityId);

    /**
     * 根据用户名查询
     */
    Optional<Employee> findByUsername(String username);

    /**
     * 根据手机号查询
     */
    Optional<Employee> findByPhone(String phone);

    /**
     * 根据邮箱查询
     */
    Optional<Employee> findByEmail(String email);

    /**
     * 检查用户名是否存在
     */
    boolean existsByUsername(String username);

    /**
     * 检查手机号是否存在
     */
    boolean existsByPhone(String phone);

    /**
     * 检查邮箱是否存在
     */
    boolean existsByEmail(String email);

    /**
     * 检查岗位是否被引用（删除岗位前的守卫）
     */
    boolean existsByPostId(Long postId);

    /**
     * 检查部门下是否还有员工（删除部门前的守卫）
     */
    boolean existsByDeptId(Long deptId);

    /**
     * 分页查询员工列表
     */
    Page<Employee> listPage(Page<EmployeeDO> page, String keyword, Long deptId, Long postId, Integer status);

    /**
     * 按查询条件统计员工总数（导出的上限判断用，不取数据）
     */
    long count(String keyword, Long deptId, Long postId, Integer status);

    /**
     * 根据ID删除（逻辑删除）
     */
    void removeById(Long id);

    /**
     * 根据identityId删除（逻辑删除）
     */
    void removeByIdentityId(Long identityId);

    /**
     * 获取所有员工
     */
    List<Employee> listAll();
}

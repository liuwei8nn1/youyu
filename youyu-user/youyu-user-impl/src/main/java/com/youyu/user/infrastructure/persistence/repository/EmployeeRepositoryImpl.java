package com.youyu.user.infrastructure.persistence.repository;

import java.util.List;
import java.util.Optional;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.youyu.framework.datasource.mybatis.MerchantScopedRepositoryImpl;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import com.youyu.framework.web.util.PageUtil;
import com.youyu.user.domain.model.Employee;
import com.youyu.user.domain.repository.EmployeeRepository;
import com.youyu.user.infrastructure.persistence.converter.EmployeeConverter;
import com.youyu.user.infrastructure.persistence.entity.EmployeeDO;
import com.youyu.user.infrastructure.persistence.mapper.EmployeeMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;
import org.springframework.util.StringUtils;

/**
 * 员工资料仓储实现
 * <p>
 * 继承 {@link MerchantScopedRepositoryImpl}，商户边界由基类保证：
 * 商户员工只能读写本商户的员工，平台员工可见全平台。
 * <p>
 * <b>约定</b>：登录链路（findByUsername / findByPhone / findByEmail / existsByXxx）
 * 由 auth 服务在无用户上下文时调用，username/phone 全局唯一，无需商户维度。
 */
@Slf4j
@Repository
public class EmployeeRepositoryImpl extends MerchantScopedRepositoryImpl<EmployeeDO, EmployeeMapper, Long>
        implements EmployeeRepository {

    @Override
    public Long save(Employee employee) {
        EmployeeDO employeeDO = EmployeeConverter.INSTANCE.toDO(employee);
        super.save(employeeDO);
        log.info("员工资料保存成功，identityId: {}, merchantId: {}", employeeDO.getIdentityId(), employeeDO.getMerchantId());
        return employeeDO.getId();
    }

    @Override
    public void update(Employee employee) {
        EmployeeDO employeeDO = EmployeeConverter.INSTANCE.toDO(employee);
        super.update(employeeDO);
        log.info("员工资料更新成功，id: {}", employee.getId());
    }

    @Override
    public Optional<Employee> findById(Long id) {
        return Optional.ofNullable(EmployeeConverter.INSTANCE.toDomain(super.get(id)));
    }

    @Override
    public Optional<Employee> findByIdentityId(Long identityId) {
        SmartQueryWrapper<EmployeeDO> wrapper = new SmartQueryWrapper<EmployeeDO>()
                .eq(EmployeeDO.IDENTITY_ID, identityId);
        return Optional.ofNullable(EmployeeConverter.INSTANCE.toDomain(selectOne(wrapper)));
    }

    @Override
    public Optional<Employee> findByUsername(String username) {
        SmartQueryWrapper<EmployeeDO> wrapper = new SmartQueryWrapper<EmployeeDO>()
                .eq(EmployeeDO.USERNAME, username);
        return Optional.ofNullable(EmployeeConverter.INSTANCE.toDomain(selectOne(wrapper)));
    }

    @Override
    public Optional<Employee> findByPhone(String phone) {
        SmartQueryWrapper<EmployeeDO> wrapper = new SmartQueryWrapper<EmployeeDO>()
                .eq(EmployeeDO.PHONE, phone);
        return Optional.ofNullable(EmployeeConverter.INSTANCE.toDomain(selectOne(wrapper)));
    }

    @Override
    public Optional<Employee> findByEmail(String email) {
        SmartQueryWrapper<EmployeeDO> wrapper = new SmartQueryWrapper<EmployeeDO>()
                .eq(EmployeeDO.EMAIL, email);
        return Optional.ofNullable(EmployeeConverter.INSTANCE.toDomain(selectOne(wrapper)));
    }

    @Override
    public boolean existsByUsername(String username) {
        return count(new SmartQueryWrapper<EmployeeDO>().eq(EmployeeDO.USERNAME, username)) > 0;
    }

    @Override
    public boolean existsByPhone(String phone) {
        return count(new SmartQueryWrapper<EmployeeDO>().eq(EmployeeDO.PHONE, phone)) > 0;
    }

    @Override
    public boolean existsByEmail(String email) {
        return count(new SmartQueryWrapper<EmployeeDO>().eq(EmployeeDO.EMAIL, email)) > 0;
    }

    @Override
    public boolean existsByPostId(Long postId) {
        return count(new SmartQueryWrapper<EmployeeDO>().eq(EmployeeDO.POST_ID, postId)) > 0;
    }

    @Override
    public boolean existsByDeptId(Long deptId) {
        return count(new SmartQueryWrapper<EmployeeDO>().eq(EmployeeDO.DEPT_ID, deptId)) > 0;
    }

    @Override
    public Page<Employee> listPage(Page<EmployeeDO> page, String keyword, Long deptId, Long postId, Integer status) {
        log.debug("查询员工列表 - page: {}, size: {}, keyword: {}, deptId: {}, postId: {}, status: {}",
                page.getCurrent(), page.getSize(), keyword, deptId, postId, status);

        // 复用基类的 scope() 追加商户边界（baseDao 收到的是已加条件的 wrapper）
        Page<EmployeeDO> doPage = baseDao.selectPage(page, scope(buildListWrapper(keyword, deptId, postId, status)));

        log.debug("查询结果 - total: {}, records count: {}", doPage.getTotal(),
                doPage.getRecords() != null ? doPage.getRecords().size() : 0);

        // 使用 PageUtil 转换，不创建新对象
        return PageUtil.convert(doPage, EmployeeConverter.INSTANCE::toDomain);
    }

    @Override
    public long count(String keyword, Long deptId, Long postId, Integer status) {
        return super.count(buildListWrapper(keyword, deptId, postId, status));
    }

    /**
     * 列表与计数共用的查询条件，保证「导出行数上限」判定与实际导出范围一致
     */
    private SmartQueryWrapper<EmployeeDO> buildListWrapper(String keyword, Long deptId, Long postId, Integer status) {
        SmartQueryWrapper<EmployeeDO> wrapper = new SmartQueryWrapper<EmployeeDO>();

        if (StringUtils.hasText(keyword)) {
            wrapper.and(w -> w
                    .like(EmployeeDO.USERNAME, keyword)
                    .or().like(EmployeeDO.PHONE, keyword)
                    .or().like(EmployeeDO.EMAIL, keyword)
            );
        }
        if (deptId != null) {
            wrapper.eq(EmployeeDO.DEPT_ID, deptId);
        }
        if (postId != null) {
            wrapper.eq(EmployeeDO.POST_ID, postId);
        }
        if (status != null) {
            wrapper.eq(EmployeeDO.STATUS, status);
        }
        return wrapper;
    }

    @Override
    public void removeById(Long id) {
        boolean removed = super.deleteById(id);
        log.info("员工资料删除{}，id: {}", removed ? "成功" : "未命中（可能不属于当前商户）", id);
    }

    @Override
    public void removeByIdentityId(Long identityId) {
        int removed = baseDao.delete(scope(new SmartQueryWrapper<EmployeeDO>().eq(EmployeeDO.IDENTITY_ID, identityId)));
        log.info("员工资料删除完成，identityId: {}, 影响行数: {}", identityId, removed);
    }

    @Override
    public List<Employee> listAll() {
        return findAll().stream()
                .map(EmployeeConverter.INSTANCE::toDomain)
                .toList();
    }
}

package com.youyu.user.infrastructure.persistence.repository;

import java.util.List;
import java.util.Optional;

import com.youyu.framework.datasource.mybatis.MerchantScopedRepositoryImpl;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import com.youyu.user.domain.model.Dept;
import com.youyu.user.domain.repository.DeptRepository;
import com.youyu.user.infrastructure.persistence.converter.DeptConverter;
import com.youyu.user.infrastructure.persistence.entity.DeptDO;
import com.youyu.user.infrastructure.persistence.mapper.DeptMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;

/**
 * 部门仓储实现
 * <p>
 * 继承 {@link MerchantScopedRepositoryImpl}，商户边界由基类保证：
 * 商户员工的部门树在本商户内自成体系，看不到也改不了别家（以及平台）的部门。
 */
@Slf4j
@Repository
public class DeptRepositoryImpl extends MerchantScopedRepositoryImpl<DeptDO, DeptMapper, Long>
        implements DeptRepository {

    @Override
    public Long save(Dept dept) {
        DeptDO deptDO = DeptConverter.INSTANCE.toDO(dept);
        super.save(deptDO);
        log.info("部门保存成功，deptId: {}, merchantId: {}", deptDO.getId(), deptDO.getMerchantId());
        return deptDO.getId();
    }

    @Override
    public void update(Dept dept) {
        DeptDO deptDO = DeptConverter.INSTANCE.toDO(dept);
        super.update(deptDO);
        log.info("部门更新成功，deptId: {}", dept.getId());
    }

    @Override
    public Optional<Dept> findById(Long id) {
        return Optional.ofNullable(DeptConverter.INSTANCE.toDomain(super.get(id)));
    }

    @Override
    public List<Dept> listAll() {
        SmartQueryWrapper<DeptDO> wrapper = new SmartQueryWrapper<DeptDO>()
                .orderByAsc(DeptDO.SORT_ORDER);
        return selectList(wrapper).stream()
                .map(DeptConverter.INSTANCE::toDomain)
                .toList();
    }

    @Override
    public List<Dept> findByParentId(Long parentId) {
        SmartQueryWrapper<DeptDO> wrapper = new SmartQueryWrapper<DeptDO>()
                .eq(DeptDO.PARENT_ID, parentId)
                .orderByAsc(DeptDO.SORT_ORDER);
        return selectList(wrapper).stream()
                .map(DeptConverter.INSTANCE::toDomain)
                .toList();
    }

    @Override
    public Optional<Dept> findByDeptCode(String deptCode) {
        SmartQueryWrapper<DeptDO> wrapper = new SmartQueryWrapper<DeptDO>()
                .eq(DeptDO.DEPT_CODE, deptCode);
        return Optional.ofNullable(DeptConverter.INSTANCE.toDomain(selectOne(wrapper)));
    }

    @Override
    public boolean removeById(Long id) {
        boolean removed = super.deleteById(id);
        if (removed) {
            log.info("部门删除成功，deptId: {}", id);
        } else {
            log.warn("部门删除未命中（可能不属于当前商户），deptId: {}", id);
        }
        return removed;
    }

    @Override
    public boolean hasChildren(Long parentId) {
        SmartQueryWrapper<DeptDO> wrapper = new SmartQueryWrapper<DeptDO>()
                .eq(DeptDO.PARENT_ID, parentId);
        return count(wrapper) > 0;
    }

    @Override
    public boolean existsByDeptCode(String deptCode) {
        return findByDeptCode(deptCode).isPresent();
    }
}

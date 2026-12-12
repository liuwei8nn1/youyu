package com.youyu.auth.infrastructure.persistence.repository;

import com.youyu.auth.domain.model.Role;
import com.youyu.auth.domain.repository.RoleRepository;
import com.youyu.auth.domain.repository.UserRoleRepository;
import com.youyu.auth.infrastructure.persistence.converter.RoleConverter;
import com.youyu.auth.infrastructure.persistence.entity.RoleDO;
import com.youyu.auth.infrastructure.persistence.mapper.RoleMapper;
import com.youyu.common.util.CollectionUtil;
import com.youyu.common.util.ObjUtil;
import com.youyu.framework.datasource.mybatis.BaseRepositoryImpl;
import com.youyu.framework.datasource.mybatis.MerchantScoped;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * 角色仓储实现
 * <p>
 * <b>为什么 RoleDO 不实现 {@code MerchantScoped}</b>：租户插件把 {@code merchant_id == 0}
 * 视为「平台身份，不受限」，于是平台调用者能看到全部商户的角色 —— 那正是本次要去掉的漏洞。
 * 角色表的语义是「归属」，不是「被隔离的业务数据」：平台只能看 {@code merchant_id = 0}，
 * 商户只能看自己的。所以这里显式追加等值条件。
 */
@Slf4j
@Repository
public class RoleRepositoryImpl extends BaseRepositoryImpl<RoleDO, RoleMapper, Long> implements RoleRepository {

    @Resource
    private UserRoleRepository userRoleRepository;

    @Override
    public int update(Role role) {
        // 走版本条件更新：0 行 = 角色已被他人改过（信息或菜单），直接判冲突，
        // 不做「重新读一遍再写」——那只会把覆盖做得更隐蔽
        this.updateChecked(RoleConverter.INSTANCE.toDO(role));
        return 1;
    }

    @Override
    public Long save(Role role) {
        RoleDO roleDO = RoleConverter.INSTANCE.toDO(role);
        baseDao.insert(roleDO);
        log.info("角色保存成功，roleId: {}, merchantId: {}", roleDO.getId(), roleDO.getMerchantId());
        return roleDO.getId();
    }

    @Override
    public Optional<Role> findById(Long id) {
        RoleDO roleDO = baseDao.selectById(id);
        return Optional.ofNullable(RoleConverter.INSTANCE.toDomain(roleDO));
    }

    @Override
    public List<Role> findByIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return CollectionUtil.emptyList();
        }
        SmartQueryWrapper<RoleDO> wrapper = new SmartQueryWrapper<RoleDO>()
                .in(RoleDO.ID, ids);
        List<RoleDO> roleDOList = baseDao.selectList(wrapper);
        return CollectionUtil.toList(roleDOList, RoleConverter.INSTANCE::toDomain);
    }

    @Override
    public Optional<Role> findByRoleCode(Long merchantId, String roleCode) {
        SmartQueryWrapper<RoleDO> wrapper = new SmartQueryWrapper<RoleDO>()
                .eq(RoleDO.MERCHANT_ID, normalize(merchantId))
                .eq(RoleDO.ROLE_CODE, roleCode);
        RoleDO roleDO = baseDao.selectOne(wrapper);
        return Optional.ofNullable(RoleConverter.INSTANCE.toDomain(roleDO));
    }

    @Override
    public List<Role> listAll(Long merchantId) {
        SmartQueryWrapper<RoleDO> wrapper = new SmartQueryWrapper<RoleDO>()
                .eq(RoleDO.MERCHANT_ID, normalize(merchantId))
                .orderByAsc(RoleDO.SORT_ORDER);
        return CollectionUtil.toList(baseDao.selectList(wrapper), RoleConverter.INSTANCE::toDomain);
    }

    @Override
    public boolean removeById(Long id) {
        int result = baseDao.deleteById(id);
        if (result > 0) {
            log.info("角色删除成功，roleId: {}", id);
        }
        return result > 0;
    }

    @Override
    public boolean existsByRoleCode(Long merchantId, String roleCode) {
        SmartQueryWrapper<RoleDO> wrapper = new SmartQueryWrapper<RoleDO>()
                .eq(RoleDO.MERCHANT_ID, normalize(merchantId))
                .eq(RoleDO.ROLE_CODE, roleCode);
        return baseDao.selectCount(wrapper) > 0;
    }

    @Override
    public List<Role> findByUserType(Integer userType, Long merchantId) {
        SmartQueryWrapper<RoleDO> wrapper = new SmartQueryWrapper<RoleDO>()
                .eq(RoleDO.USER_TYPE, userType)
                .eq(RoleDO.MERCHANT_ID, normalize(merchantId))
                .orderByAsc(RoleDO.SORT_ORDER);
        return CollectionUtil.toList(baseDao.selectList(wrapper), RoleConverter.INSTANCE::toDomain);
    }

    @Override
    public Page<Role> findPage(Page<?> page, Integer userType, Long merchantId) {
        SmartQueryWrapper<RoleDO> wrapper = new SmartQueryWrapper<RoleDO>()
                .eq(RoleDO.MERCHANT_ID, normalize(merchantId))
                .orderByAsc(RoleDO.SORT_ORDER);

        if (userType != null) {
            wrapper.eq(RoleDO.USER_TYPE, userType);
        }

        // 使用 MyBatis-Plus 的分页查询，再原地换成领域对象
        Page<RoleDO> roleDOPage = baseDao.selectPage(ObjUtil.castType(page), wrapper);
        return roleDOPage.transform(RoleConverter.INSTANCE::toDomain);
    }

    @Override
    public boolean isUsedByUsers(Long roleId) {
        // yy_user_role 就在 auth 自己的库里，直接查
        return userRoleRepository.countByRoleId(roleId) > 0;
    }

    /**
     * null 统一成平台（0）：C 端顾客与系统线程没有商户归属，
     * 它们的角色只可能是平台级的顾客角色。
     */
    private long normalize(Long merchantId) {
        return merchantId == null ? MerchantScoped.PLATFORM_MERCHANT_ID : merchantId;
    }
}

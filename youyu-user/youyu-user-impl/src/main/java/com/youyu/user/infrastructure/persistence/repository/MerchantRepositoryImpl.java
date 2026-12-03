package com.youyu.user.infrastructure.persistence.repository;

import java.util.List;
import java.util.Optional;

import com.youyu.common.util.ObjUtil;
import com.youyu.framework.datasource.mybatis.BaseRepositoryImpl;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import com.youyu.user.domain.model.Merchant;
import com.youyu.user.domain.repository.MerchantRepository;
import com.youyu.user.infrastructure.persistence.converter.MerchantConverter;
import com.youyu.user.infrastructure.persistence.entity.MerchantDO;
import com.youyu.user.infrastructure.persistence.mapper.MerchantMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;
import org.springframework.util.StringUtils;

/**
 * 商户仓储实现
 * <p>
 * <b>注意</b>：商户表是全局主数据（平台运营需要看到全部商户），
 * 因此不使用 {@code MerchantScopedRepositoryImpl}，隔离由
 * {@code MerchantApplicationService} 按调用者身份控制。
 */
@Slf4j
@Repository
public class MerchantRepositoryImpl extends BaseRepositoryImpl<MerchantDO, MerchantMapper, Long>
        implements MerchantRepository {

    @Override
    public Long save(Merchant merchant) {
        MerchantDO merchantDO = MerchantConverter.INSTANCE.toDO(merchant);
        super.save(merchantDO);
        log.info("商户保存成功，merchantId: {}, code: {}", merchantDO.getId(), merchantDO.getMerchantCode());
        return merchantDO.getId();
    }

    @Override
    public void update(Merchant merchant) {
        MerchantDO merchantDO = MerchantConverter.INSTANCE.toDO(merchant);
        super.update(merchantDO);
        log.info("商户更新成功，merchantId: {}", merchant.getId());
    }

    @Override
    public Optional<Merchant> findById(Long id) {
        return Optional.ofNullable(MerchantConverter.INSTANCE.toDomain(super.get(id)));
    }

    @Override
    public Optional<Merchant> findByCode(String merchantCode) {
        SmartQueryWrapper<MerchantDO> wrapper = new SmartQueryWrapper<MerchantDO>()
                .eq(MerchantDO.MERCHANT_CODE, merchantCode);
        return Optional.ofNullable(MerchantConverter.INSTANCE.toDomain(selectOne(wrapper)));
    }

    @Override
    public List<Merchant> listAll() {
        return findAll().stream()
                .map(MerchantConverter.INSTANCE::toDomain)
                .toList();
    }

    @Override
    public List<Merchant> findByIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        // 必须显式 super 调用：重载 findByIds(List<Long>) 更具体，直接调用会无限递归
        return super.findByIds(ids).stream()
                .map(MerchantConverter.INSTANCE::toDomain)
                .toList();
    }

    @Override
    public Page<Merchant> listPage(Page<?> page, String keyword, Integer status) {
        SmartQueryWrapper<MerchantDO> wrapper = new SmartQueryWrapper<MerchantDO>()
                // id=0 是「平台」这一特殊行（部门/岗位的 merchant_id=0 挂在它下面），
                // 不是一家可管理的商户：列表、下拉、功能权限配置都不该出现它
                .gt(MerchantDO.ID, 0);
        if (StringUtils.hasText(keyword)) {
            wrapper.like(MerchantDO.MERCHANT_NAME, keyword);
        }
        if (status != null) {
            wrapper.eq(MerchantDO.STATUS, status);
        }
        wrapper.orderByDesc(MerchantDO.ID);
        Page<MerchantDO> doPage = selectPage(ObjUtil.castType(page), wrapper);
        // 原地替换元素：不新建 Page、不新建 list
        return doPage.transform(MerchantConverter.INSTANCE::toDomain);
    }

    @Override
    public boolean existsByCode(String merchantCode) {
        SmartQueryWrapper<MerchantDO> wrapper = new SmartQueryWrapper<MerchantDO>()
                .eq(MerchantDO.MERCHANT_CODE, merchantCode);
        return count(wrapper) > 0;
    }

    @Override
    public boolean removeById(Long id) {
        boolean removed = super.deleteById(id);
        log.info("商户删除{}，merchantId: {}", removed ? "成功" : "未命中", id);
        return removed;
    }
}

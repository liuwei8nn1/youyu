package com.youyu.product.infrastructure.persistence.repository;

import com.youyu.common.util.ObjUtil;
import com.youyu.framework.datasource.mybatis.MerchantScopedRepositoryImpl;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import com.youyu.product.domain.model.Product;
import com.youyu.product.domain.query.ProductQuery;
import com.youyu.product.domain.repository.ProductRepository;
import com.youyu.product.infrastructure.persistence.converter.ProductConverter;
import com.youyu.product.infrastructure.persistence.entity.ProductDO;
import com.youyu.product.infrastructure.persistence.mapper.ProductMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;
import org.springframework.util.StringUtils;

import java.util.Optional;

/**
 * 商品仓储实现
 * <p>
 * 继承 {@link MerchantScopedRepositoryImpl}：商户员工只能操作本商户的商品。
 * <p>
 * <b>注意</b>：{@link ProductMapper#deductStock} / {@link ProductMapper#rollbackStock}
 * 是手写 SQL，无法自动追加商户条件。但它们的入参 productId 必然来自已通过
 * {@link #findById}（受商户边界保护）读出的商品，跨商户商品ID 拿不到，因此是安全的。
 */
@Slf4j
@Repository
public class ProductRepositoryImpl extends MerchantScopedRepositoryImpl<ProductDO, ProductMapper, Long>
        implements ProductRepository {

    @Override
    public void save(Product product) {
        ProductDO productDO = ProductConverter.INSTANCE.toDO(product);
        if (productDO.getId() == null) {
            super.save(productDO);
            product.setId(productDO.getId());
            log.info("商品保存成功，productId: {}, merchantId: {}", productDO.getId(), productDO.getMerchantId());
        } else {
            super.update(productDO);
            log.info("商品更新成功，productId: {}", productDO.getId());
        }
    }

    @Override
    public Optional<Product> findById(Long productId) {
        return Optional.ofNullable(ProductConverter.INSTANCE.toProduct(super.get(productId)));
    }

    @Override
    public Page<Product> listPage(Page<?> page, ProductQuery query) {
        SmartQueryWrapper<ProductDO> wrapper = new SmartQueryWrapper<ProductDO>();
        // 逻辑删除的商品（status = -1，见 Product#markAsDeleted）不在列表里出现：
        // 一旦出现，运营点「上架」就把它复活了
        wrapper.ne(ProductDO.STATUS, -1);
        if (StringUtils.hasText(query.productName())) {
            wrapper.like(ProductDO.PRODUCT_NAME, query.productName().trim());
        }
        if (query.status() != null) {
            wrapper.eq(ProductDO.STATUS, query.status());
        }
        // 平台侧按商户筛选；商户身份的强制条件由基类追加
        if (query.merchantId() != null) {
            wrapper.eq(ProductDO.MERCHANT_ID, query.merchantId());
        }
        wrapper.orderByDesc(ProductDO.ID);
        return selectPage(page, wrapper).transform(ProductConverter.INSTANCE::toProduct);
    }

    @Override
    public Page<Product> listPublicPage(Page<?> page, String keyword) {
        SmartQueryWrapper<ProductDO> wrapper = new SmartQueryWrapper<ProductDO>()
                .eq(ProductDO.STATUS, 1);
        if (StringUtils.hasText(keyword)) {
            wrapper.like(ProductDO.PRODUCT_NAME, keyword.trim());
        }
        wrapper.orderByDesc(ProductDO.ID);
        // C 端公开数据：顾客没有商户归属，直接走 baseDao，不经过 scope()
        Page<ProductDO> productPage = baseDao.selectPage(ObjUtil.castType(page), wrapper);
        return productPage.transform(ProductConverter.INSTANCE::toProduct);
    }

    @Override
    public Optional<Product> findPublicById(Long productId) {
        // C 端公开数据：不经过 scope()，只认「上架」状态
        SmartQueryWrapper<ProductDO> wrapper = new SmartQueryWrapper<ProductDO>()
                .eq("id", productId)
                .eq(ProductDO.STATUS, 1);
        return Optional.ofNullable(ProductConverter.INSTANCE.toProduct(baseDao.selectOne(wrapper)));
    }

    @Override
    public void update(Product product) {
        ProductDO productDO = ProductConverter.INSTANCE.toDO(product);
        super.update(productDO);
        log.info("商品更新成功，productId: {}", productDO.getId());
    }

    @Override
    public boolean deductStock(Long productId, Integer quantity) {
        int rows = baseDao.deductStock(productId, quantity);
        return rows > 0;
    }

    @Override
    public void rollbackStock(Long productId, Integer quantity) {
        int rows = baseDao.rollbackStock(productId, quantity);
        if (rows == 0) {
            log.warn("库存回滚失败，商品可能不存在，productId: {}, quantity: {}", productId, quantity);
        } else {
            log.info("库存回滚成功，productId: {}, quantity: {}", productId, quantity);
        }
    }
}

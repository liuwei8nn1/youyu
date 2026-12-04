package com.youyu.product.application.service;

import com.youyu.common.exception.DomainException;
import com.youyu.common.i18n.I18N;
import com.youyu.product.constant.ProductI18nKey;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.youyu.basics.api.operlog.dto.OperLogMessage;
import com.youyu.basics.sdk.operlog.OperLogParams;
import com.youyu.basics.sdk.operlog.OperLogPublisher;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.product.api.dto.ProductDetailDTO;
import com.youyu.product.domain.model.*;
import com.youyu.product.domain.repository.*;
import com.youyu.product.domain.service.ProductDomainService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import jakarta.annotation.Resource;

@Slf4j
@Service
public class ProductApplicationService {

    @Resource
    private ProductDomainService productDomainService;
    @Resource
    private ProductRepository productRepository;
    @Resource
    private CategoryRepository categoryRepository;
    @Resource
    private PriceHistoryRepository priceHistoryRepository;
    @Resource
    private StockFlowRepository stockFlowRepository;
    @Resource
    private OperLogPublisher operLogPublisher;
    public Product getProduct(Long productId) {
        return productRepository.findById(productId)
            .orElseThrow(() -> new RuntimeException("商品不存在，productId: " + productId));
    }

    public boolean isSeckillProduct(Long productId) {
        Product product = getProduct(productId);
        return product.isInSeckillPeriod();
    }

    public void initProductStock(Long productId, Long stock) {
        productDomainService.initStock(productId, stock);
    }

    public Long getProductStock(Long productId) {
        return productDomainService.getStock(productId);
    }

    /**
     * 回滚数据库库存（普通订单超时取消补偿）
     */
    public void rollbackStock(Long productId, Integer quantity) {
        productRepository.rollbackStock(productId, quantity);
    }

    @Transactional
    public Long createProduct(String productName, String description, BigDecimal price, Long stock) {
        log.info("开始创建商品，productName: {}", productName);

        // 一商品一商户：商品必须归属于某个商户。
        // 平台员工（merchantId 为 0）没有店铺身份，无法建商品——这是刻意的 fail closed，
        // 否则会插入 merchant_id=0 的孤儿商品，后续商户后台永远看不到也清理不掉。
        Long merchantId = UserContextHolder.getMerchantId();
        if (merchantId == null || merchantId == 0L) {
            throw new IllegalArgumentException(I18N.msg(ProductI18nKey.PRODUCT_MERCHANT_REQUIRED));
        }

        Product product = Product.create(productName, description, price, stock);
        product.setMerchantId(merchantId);
        product.validate();
        productRepository.save(product);

        log.info("商品创建成功，productId: {}, merchantId: {}", product.getId(), merchantId);

        Map<String, Object> params = new LinkedHashMap<>();
        params.put("productId", product.getId());
        params.put("productName", productName);
        params.put("price", price);
        params.put("stock", stock);
        operLogPublisher.publish(OperLogMessage.builder()
                .module("product")
                .operation("创建商品")
                .params(OperLogParams.of(params))
                .build());

        return product.getId();
    }

    @Transactional
    public void updateProduct(Long productId, String productName, String description, BigDecimal price) {
        log.info("开始更新商品，productId: {}", productId);

        Product product = productRepository.findById(productId)
            .orElseThrow(() -> new RuntimeException("商品不存在，productId: " + productId));

        if (price != null && !price.equals(product.getPrice())) {
            // 商户归属从商品继承：平台员工改价时上下文没有 merchantId，
            // 若不显式带上就会插入 NULL，违反 yy_price_history.merchant_id NOT NULL
            PriceHistory priceHistory = PriceHistory.create(
                product.getMerchantId(), productId, product.getPrice(), price, "商品更新", "system"
            );
            priceHistoryRepository.save(priceHistory);
        }

        product.updateInfo(productName, description, price);
        productRepository.update(product);

        log.info("商品更新成功，productId: {}", productId);

        Map<String, Object> params = new LinkedHashMap<>();
        params.put("productId", productId);
        params.put("productName", productName);
        params.put("description", description);
        params.put("price", price);
        operLogPublisher.publish(OperLogMessage.builder()
                .module("product")
                .operation("更新商品")
                .merchantId(product.getMerchantId())
                .params(OperLogParams.of(params))
                .build());
    }

    @Transactional
    public void putOnShelf(Long productId) {
        log.info("开始上架商品，productId: {}", productId);

        Product product = productRepository.findById(productId)
            .orElseThrow(() -> new RuntimeException("商品不存在，productId: " + productId));

        product.putOnShelf();
        productRepository.update(product);

        log.info("商品上架成功，productId: {}", productId);
    }

    @Transactional
    public void takeOffShelf(Long productId) {
        log.info("开始下架商品，productId: {}", productId);

        Product product = productRepository.findById(productId)
            .orElseThrow(() -> new RuntimeException("商品不存在，productId: " + productId));

        product.takeOffShelf();
        productRepository.update(product);

        log.info("商品下架成功，productId: {}", productId);
    }

    @Transactional
    public void deleteProduct(Long productId) {
        log.info("开始删除商品，productId: {}", productId);

        Product product = productRepository.findById(productId)
            .orElseThrow(() -> new RuntimeException("商品不存在，productId: " + productId));

        product.markAsDeleted();
        productRepository.update(product);

        log.info("商品删除成功，productId: {}", productId);

        operLogPublisher.publish(OperLogMessage.builder()
                .module("product")
                .operation("删除商品")
                .merchantId(product.getMerchantId())
                .params(OperLogParams.of(Map.of("productId", productId)))
                .build());
    }

    @Transactional
    public Long createCategory(String categoryName, Long parentId, Integer level, Integer sortOrder) {
        log.info("开始创建商品分类，categoryName: {}, parentId: {}", categoryName, parentId);

        Category category;
        if (parentId == null || parentId == 0) {
            category = Category.createRoot(categoryName, sortOrder);
        } else {
            category = Category.createChild(categoryName, parentId, level, sortOrder);
        }

        category.validate();
        categoryRepository.save(category);

        log.info("商品分类创建成功，categoryId: {}", category.getId());
        return category.getId();
    }

    public List<Category> getCategoryTree() {
        return categoryRepository.findCategoryTree();
    }

    public List<PriceHistory> getPriceHistory(Long productId, Integer limit) {
        return priceHistoryRepository.findByProductId(productId, limit != null ? limit : 10);
    }

    public List<StockFlow> getStockFlow(Long productId, Integer limit) {
        return stockFlowRepository.findByProductId(productId, limit != null ? limit : 10);
    }

    /**
     * 查询商品详情(供其他微服务调用)
     *
     * @param productId 商品ID
     * @return 商品详情DTO
     */
    public ProductDetailDTO getProductDetail(Long productId) {
        log.info("查询商品详情，productId: {}", productId);

        Product product = productRepository.findById(productId)
            .orElseThrow(() -> new RuntimeException("商品不存在，productId: " + productId));
        
        // 检查商品是否已删除
        if (product.isDeleted()) {
            throw new DomainException(I18N.msg(ProductI18nKey.PRODUCT_DELETED, productId));
        }
        
        // 检查商品是否上架
        if (!product.isOnShelf()) {
            throw new DomainException(I18N.msg(ProductI18nKey.PRODUCT_NOT_ON_SHELF, productId));
        }
        
        // 转换为 DTO
        ProductDetailDTO dto = new ProductDetailDTO();
        dto.setProductId(product.getId());
        dto.setMerchantId(product.getMerchantId());
        dto.setProductName(product.getProductName());
        dto.setPrice(product.getPrice());
        dto.setStock(product.getStock());
        dto.setStatus(product.getStatus());
        dto.setSeckill(product.getSeckill());
        
        log.info("商品详情查询成功，productId: {}, productName: {}", productId, product.getProductName());
        return dto;
    }
}
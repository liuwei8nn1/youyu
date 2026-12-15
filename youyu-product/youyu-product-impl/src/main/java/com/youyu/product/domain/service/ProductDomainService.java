package com.youyu.product.domain.service;

import com.youyu.common.exception.GenericErrorCode;
import com.youyu.product.api.constant.ProductI18nKey;
import com.youyu.product.domain.model.Product;
import com.youyu.product.domain.repository.ProductRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import jakarta.annotation.Resource;
import com.youyu.common.exception.BusinessFaultException;

/**
 * 商品领域服务
 * <p>
 * <b>商品库存在 {@code yy_product.stock}，只有一个真值来源</b>。历史上这里还有一套
 * Redis 库存（Lua 扣减 / INCRBY 回补），但没有任何下单链路使用它，唯一读它的
 * {@code /product/stock} 接口因此长期返回 0 或陈旧值，已整体移除——
 * 秒杀库存走 seckill 自己的 Redis Key，与商品库存是两套配额，不要混。
 */
@Slf4j
@Service
public class ProductDomainService {

    @Resource
    private ProductRepository productRepository;

    /**
     * 扣减数据库库存
     * <p>
     * 入参是调用方已经读到的商品（含商户归属与原库存）：调用方要先用它写「扣减凭证」，
     * 所以不能在方法内部再读一次——两次读之间的差额会让流水里的 {@code before_stock} 失真。
     * 真正的扣减仍由 {@code stock >= quantity} 的原子 SQL 保证不会扣成负数。
     *
     * @param product  扣减前的商品
     * @param quantity 扣减数量
     */
    public void deductStockFromDatabase(Product product, Integer quantity) {
        log.info("开始数据库扣减库存，productId: {}, quantity: {}", product.getId(), quantity);

        if (!product.isStockSufficient(quantity)) {
            log.warn("库存不足，productId: {}, quantity: {}, currentStock: {}",
                product.getId(), quantity, product.getStock());
            throw BusinessFaultException.withKey(GenericErrorCode.STOCK_INSUFFICIENT, ProductI18nKey.PRODUCT_STOCK_INSUFFICIENT, 
                product.getStock(),  quantity);
        }

        boolean success = productRepository.deductStock(product.getId(), quantity);
        if (!success) {
            log.warn("数据库扣减失败（并发冲突），productId: {}, quantity: {}", product.getId(), quantity);
            throw BusinessFaultException.withKey(GenericErrorCode.CONFLICT, ProductI18nKey.PRODUCT_STOCK_DEDUCT_FAILED);
        }

        log.info("数据库库存扣减成功，productId: {}, quantity: {}", product.getId(), quantity);
    }
}

package com.youyu.product.infrastructure.persistence.mapper;

import com.youyu.framework.datasource.mybatis.BaseDao;
import com.youyu.product.infrastructure.persistence.entity.ProductDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface ProductMapper extends BaseDao<ProductDO> {

    /**
     * 扣减库存（数据库乐观锁：靠 {@code stock >= quantity} 保证不会扣成负数）
     * <p>
     * <b>注意</b>：这是手写 SQL，无法像租户插件那样自动追加
     * {@code merchant_id} 条件。安全性依赖于入参 {@code productId} 必然来自
     * {@link ProductRepositoryImpl#findById} 这类已受商户边界保护的查询——
     * 商户员工传不出别家商户的 productId。若将来出现可任意指定 productId 的入口，
     * 这里必须补上商户条件。
     *
     * @param productId 商品ID
     * @param quantity  扣减数量
     * @return 影响行数
     */
    @Update("""
            UPDATE yy_product
            SET stock = stock - #{quantity}, update_time = CURRENT_TIMESTAMP
            WHERE id = #{productId} AND stock >= #{quantity}
            """)
    int deductStock(@Param("productId") Long productId, @Param("quantity") Integer quantity);

    /**
     * 回滚库存（订单超时未支付时调用）
     * <p>
     * 商户边界的安全性与 {@link #deductStock} 相同，依赖入参 productId 的来源可信。
     *
     * @param productId 商品ID
     * @param quantity  回滚数量
     * @return 影响行数
     */
    @Update("""
            UPDATE yy_product
            SET stock = stock + #{quantity}, update_time = CURRENT_TIMESTAMP
            WHERE id = #{productId}
            """)
    int rollbackStock(@Param("productId") Long productId, @Param("quantity") Integer quantity);
}
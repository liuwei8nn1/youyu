package com.youyu.product.infrastructure.persistence.mapper;

import com.youyu.framework.datasource.mybatis.BaseDao;
import com.youyu.product.infrastructure.persistence.entity.StockFlowDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface StockFlowMapper extends BaseDao<StockFlowDO> {

    /**
     * 给仍生效的出库流水打上回补时间（毫秒）
     * <p>
     * {@code revert_time = 0} 既是「仍生效」的判定，也是幂等闸门：并发/重复的回补消息
     * 只有一个能把 0 改成时间戳，其余改到 0 行、直接跳过。
     *
     * @return 1-本次标记成功；0-没有可标记的记录
     */
    @Update("""
            UPDATE yy_stock_flow
            SET revert_time = #{revertTime}, update_time = CURRENT_TIMESTAMP
            WHERE order_no = #{orderNo} AND flow_type = 'OUT' AND revert_time = 0 AND delete_time = 0
            """)
    int revertByOrderNo(@Param("orderNo") String orderNo, @Param("revertTime") Long revertTime);
}
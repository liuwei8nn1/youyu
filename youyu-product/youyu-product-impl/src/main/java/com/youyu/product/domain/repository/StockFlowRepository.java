package com.youyu.product.domain.repository;

import com.youyu.product.domain.model.StockFlow;

import java.util.List;

public interface StockFlowRepository {

    void save(StockFlow stockFlow);

    /**
     * 幂等保存：同一订单的同一类型只允许一条仍在生效（{@code revert_time = 0}）的记录
     * <p>
     * 依赖唯一键 {@code (order_no, flow_type, revert_time)}：撞键说明这一单的扣减早就成功过，
     * 调用方应当跳过本次扣减（远程已扣、本地回滚/崩溃后消息重投的典型场景）。
     *
     * @param stockFlow 待写入的流水（{@code orderNo} 为空时不做幂等约束）
     * @return true-本次插入成功；false-已存在生效记录
     */
    boolean saveIfAbsent(StockFlow stockFlow);

    /**
     * 回补：把该订单仍生效的出库流水打上回补时间（毫秒）
     * <p>
     * 不追加 IN 流水，取消状态就记在原出库行上，因此对账必须按 {@code revert_time = 0} 过滤。
     *
     * @param orderNo 订单号
     * @return true-本次标记成功，调用方应继续回补库存；false-没有可回补的生效记录（已回补过或从未扣过）
     */
    boolean revertOutFlow(String orderNo);

    List<StockFlow> findByProductId(Long productId, Integer limit);
}
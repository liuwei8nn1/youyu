package com.youyu.product.infrastructure.persistence.repository;

import com.youyu.framework.datasource.mybatis.MerchantScopedRepositoryImpl;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import com.youyu.product.domain.model.StockFlow;
import com.youyu.product.domain.repository.StockFlowRepository;
import com.youyu.product.infrastructure.persistence.converter.StockFlowConverter;
import com.youyu.product.infrastructure.persistence.entity.StockFlowDO;
import com.youyu.product.infrastructure.persistence.mapper.StockFlowMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;

/**
 * 库存流水仓储实现
 * <p>继承 {@link MerchantScopedRepositoryImpl}，商户员工只能看本商户的库存流水
 */
@Slf4j
@Repository
public class StockFlowRepositoryImpl extends MerchantScopedRepositoryImpl<StockFlowDO, StockFlowMapper, Long>
        implements StockFlowRepository {

    @Override
    public void save(StockFlow stockFlow) {
        StockFlowDO stockFlowDO = StockFlowConverter.INSTANCE.toDO(stockFlow);
        super.save(stockFlowDO);
        stockFlow.setId(stockFlowDO.getId());
        log.info("库存流水保存成功，id: {}", stockFlowDO.getId());
    }

    @Override
    public boolean saveIfAbsent(StockFlow stockFlow) {
        StockFlowDO stockFlowDO = StockFlowConverter.INSTANCE.toDO(stockFlow);
        try {
            super.save(stockFlowDO);
        } catch (DuplicateKeyException e) {
            // 撞 uk_order_no_flow_revert：这一单在 revert_time=0 上已经有同类型流水，
            // 说明扣减早就成功过（远程成功 + 调用方事务回滚/崩溃后消息重投）
            log.info("同一订单已有生效中的库存流水，判定为重复扣减，orderNo: {}, flowType: {}",
                    stockFlow.getOrderNo(), stockFlow.getFlowType());
            return false;
        }
        stockFlow.setId(stockFlowDO.getId());
        return true;
    }

    @Override
    public boolean revertOutFlow(String orderNo) {
        if (orderNo == null) {
            // 没有订单号的流水（运营调库）不存在回补语义
            return true;
        }
        int rows = baseDao.revertByOrderNo(orderNo, System.currentTimeMillis());
        if (rows == 0) {
            log.info("没有可回补的生效出库流水（已回补过或从未扣过），orderNo: {}", orderNo);
            return false;
        }
        log.info("库存流水已标记回补，orderNo: {}", orderNo);
        return true;
    }

    @Override
    public List<StockFlow> findByProductId(Long productId, Integer limit) {
        SmartQueryWrapper<StockFlowDO> wrapper = new SmartQueryWrapper<StockFlowDO>()
                .eq(StockFlowDO.PRODUCT_ID, productId)
                .orderByDesc(StockFlowDO.CREATE_TIME)
                .last("LIMIT " + limit);
        List<StockFlowDO> doList = selectList(wrapper);
        List<StockFlow> result = new ArrayList<>();
        for (StockFlowDO stockFlowDO : doList) {
            result.add(StockFlowConverter.INSTANCE.toDomain(stockFlowDO));
        }
        return result;
    }
}

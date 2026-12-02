package com.youyu.seckill.application.service;

import com.youyu.seckill.api.dto.SeckillStockRollbackMessage;
import com.youyu.seckill.domain.service.SeckillStockDomainService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import jakarta.annotation.Resource;

@Slf4j
@Service
public class SeckillStockRollbackApplicationService {

    @Resource
    private SeckillStockDomainService stockDomainService;
    public void rollback(SeckillStockRollbackMessage message) {
        stockDomainService.rollbackStock(message.getProductId(), message.getQuantity());
        stockDomainService.rollbackUserPurchase(
            message.getUserId(),
            message.getProductId(),
            message.getQuantity()
        );
    }
}
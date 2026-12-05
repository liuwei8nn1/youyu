package com.youyu.product.interfaces.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import com.youyu.basics.api.operlog.dto.OperLogMessage;
import com.youyu.basics.sdk.operlog.OperLogParams;
import com.youyu.basics.sdk.operlog.OperLogPublisher;
import com.youyu.framework.mq.enhancer.dlq.DeadLetterAdminService;
import com.youyu.framework.mq.enhancer.dlq.admin.AbstractDeadLetterController;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 商品服务的 MQ 死信运维接口，路由与鉴权见基类。
 */
@Tag(name = "MQ 死信运维", description = "商品服务的 MQ 死信运维接口（路由与鉴权见框架基类）")
@RestController
@RequestMapping("/mq-dead-letter")
public class MqDeadLetterController extends AbstractDeadLetterController {

    private final OperLogPublisher operLogPublisher;

    public MqDeadLetterController(ObjectProvider<DeadLetterAdminService> adminServiceProvider,
                                  OperLogPublisher operLogPublisher) {
        super(adminServiceProvider);
        this.operLogPublisher = operLogPublisher;
    }

    @Override
    protected void publishAudit(String operation, Map<String, Object> params) {
        operLogPublisher.publish(OperLogMessage.builder()
                .module("product")
                .operation(operation)
                .params(OperLogParams.of(params))
                .build());
    }
}

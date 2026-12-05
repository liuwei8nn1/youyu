package com.youyu.seckill.interfaces.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.youyu.basics.api.operlog.dto.OperLogMessage;
import com.youyu.basics.sdk.operlog.OperLogParams;
import com.youyu.basics.sdk.operlog.OperLogPublisher;
import com.youyu.framework.mq.compensation.admin.AbstractMqCompensationController;
import com.youyu.framework.mq.compensation.admin.MqCompensationAdminService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 秒杀服务的 MQ 补偿运维接口，路由与鉴权见基类。
 */
@Tag(name = "MQ 补偿运维", description = "秒杀服务的 MQ 补偿运维接口（路由与鉴权见框架基类）")
@RestController
@RequestMapping("/mq-compensation")
public class MqCompensationController extends AbstractMqCompensationController {

    private final OperLogPublisher operLogPublisher;

    public MqCompensationController(ObjectProvider<MqCompensationAdminService> adminServiceProvider,
                                    OperLogPublisher operLogPublisher) {
        super(adminServiceProvider);
        this.operLogPublisher = operLogPublisher;
    }

    @Override
    protected void publishAudit(String operation, Map<String, Object> params) {
        operLogPublisher.publish(OperLogMessage.builder()
                .module("seckill")
                .operation(operation)
                .params(OperLogParams.of(params))
                .build());
    }
}

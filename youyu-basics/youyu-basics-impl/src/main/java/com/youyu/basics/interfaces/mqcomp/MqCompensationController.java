package com.youyu.basics.interfaces.mqcomp;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.youyu.framework.mq.compensation.admin.AbstractMqCompensationController;
import com.youyu.framework.mq.compensation.admin.MqCompensationAdminService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 基础服务的 MQ 补偿运维接口，路由与鉴权见基类。
 * <p>
 * 本服务是审计日志的落库方，重放动作不写操作日志，避免 Feign 自调用。
 */
@Tag(name = "MQ 补偿运维", description = "基础服务的 MQ 补偿运维接口（路由与鉴权见框架基类）")
@RestController
@RequestMapping("/mq-compensation")
public class MqCompensationController extends AbstractMqCompensationController {

    public MqCompensationController(ObjectProvider<MqCompensationAdminService> adminServiceProvider) {
        super(adminServiceProvider);
    }
}

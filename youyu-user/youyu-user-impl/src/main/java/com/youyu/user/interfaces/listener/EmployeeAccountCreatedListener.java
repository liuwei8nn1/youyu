package com.youyu.user.interfaces.listener;

import com.youyu.auth.api.dto.EmployeeAccountCreatedMessage;
import com.youyu.framework.context.MerchantContextHolder;
import com.youyu.framework.mq.core.annotation.MqConsumer;
import com.youyu.framework.mq.core.annotation.MqHandler;
import com.youyu.user.application.service.EmployeeApplicationService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 员工账号创建完成事件消费者（auth → user）
 * <p>
 * {@code runWithoutTenantScope} 是必须的：MQ 消费线程没有登录上下文，
 * 租户插件（{@code MerchantTenantLineHandler}）对这种情况是 fail closed 直接抛异常的
 * （见 {@link MerchantContextHolder}），不是静默放行。
 * <p>
 * 消费失败交给框架重试（默认 5 次指数退避）→ 耗尽写死信表；
 * 业务侧靠 {@code bindAccount} 的幂等设计保证重投不会写出重复数据。
 */
@Slf4j
@Component
@MqConsumer(group = "employee_account_bind")
public class EmployeeAccountCreatedListener {

    @Resource
    private EmployeeApplicationService employeeApplicationService;

    @MqHandler(topic = EmployeeAccountCreatedMessage.TOPIC)
    public void onAccountCreated(EmployeeAccountCreatedMessage message) {
        log.info("收到员工账号创建完成事件，employeeId: {}, identityId: {}",
                message.employeeId(), message.identityId());
        MerchantContextHolder.runWithoutTenantScope(
                () -> employeeApplicationService.bindAccount(message));
    }
}

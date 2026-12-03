package com.youyu.auth.interfaces.listener;

import com.youyu.auth.api.dto.EmployeeAccountCreatedMessage;
import com.youyu.auth.application.service.UserIdentityApplicationService;
import com.youyu.user.api.dto.EmployeeAccountCreateMessage;
import com.youyu.framework.mq.core.SendRequest;
import com.youyu.framework.mq.core.YouYuMqTemplate;
import com.youyu.framework.mq.core.annotation.MqConsumer;
import com.youyu.framework.mq.core.annotation.MqHandler;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 员工账号创建事件消费者（user → auth）
 * <p>
 * 身份创建是幂等的（按 {@code userId} 查已有记录），所以允许整条消息重投。
 */
@Slf4j
@Component
@MqConsumer(group = "employee_account_create")
public class EmployeeAccountCreateListener {

    @Resource
    private UserIdentityApplicationService userIdentityApplicationService;
    @Resource
    private YouYuMqTemplate youYuMqTemplate;

    @MqHandler(topic = EmployeeAccountCreateMessage.TOPIC)
    public void onCreate(EmployeeAccountCreateMessage message) {
        log.info("收到员工账号创建事件，employeeId: {}, username: {}",
                message.employeeId(), message.username());

        Long identityId = userIdentityApplicationService.createOrGetStaffIdentity(
                message.employeeId(),
                message.username(),
                message.passwordHash(),
                message.enabled(),
                message.merchantId());

        // 回执必须「发不出去就抛」：普通 send 会把失败吞掉、写补偿表后正常返回，
        // 消费端于是 ACK 掉这条消息，员工那边永远等不到 identity_id。
        // sendWithoutCompensation 让异常冒出去，框架重试整条消息；身份创建幂等，重投只会再发一次回执。
        youYuMqTemplate.sendWithoutCompensation(SendRequest.of(
                EmployeeAccountCreatedMessage.TOPIC,
                new EmployeeAccountCreatedMessage(
                        message.employeeId(), identityId, message.username(), message.roleIds())));
    }
}

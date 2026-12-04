package com.youyu.user.application.event;

import com.youyu.framework.mq.core.YouYuMqTemplate;
import com.youyu.user.api.dto.EmployeeAccountCreateMessage;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 员工账号事件发布器
 * <p>
 * <b>必须在事务提交后发</b>：事务内发，本地回滚了消息已经出去，auth 照样建身份，
 * 等于把「孤儿身份」换了个地方产生。用 {@code afterCommit} 保证「员工行真的存在」才通知对端。
 * <p>
 * 发送失败由 {@code DefaultYouYuMqTemplate} 落补偿表（不抛异常），重发依赖
 * {@code youyu.mq.compensation.schedule.enabled=true}；不开就只是落表待人工。
 */
@Slf4j
@Component
public class EmployeeAccountEventPublisher {

    @Resource
    private YouYuMqTemplate youYuMqTemplate;

    /**
     * 发布账号创建事件（当前事务提交后执行）
     */
    public void publishCreate(EmployeeAccountCreateMessage message) {
        afterCommit(() -> {
            log.info("发布员工账号创建事件，employeeId: {}, username: {}",
                    message.employeeId(), message.username());
            youYuMqTemplate.send(EmployeeAccountCreateMessage.TOPIC, message);
        });
    }

    private void afterCommit(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            action.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }
}

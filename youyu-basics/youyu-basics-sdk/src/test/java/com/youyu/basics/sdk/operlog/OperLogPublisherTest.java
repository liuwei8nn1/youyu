package com.youyu.basics.sdk.operlog;

import com.youyu.basics.api.operlog.OperLogLimits;
import com.youyu.basics.api.operlog.OperLogServiceApi;
import com.youyu.basics.api.operlog.dto.OperLogMessage;
import com.youyu.common.model.Result;
import com.youyu.framework.context.MerchantContextHolder;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.common.context.UserInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link OperLogPublisher} 的上下文补全与安全特性测试。
 * <p>
 * 守住四条最容易回归的约定：
 * <ol>
 *   <li>操作人必须取 {@code sid}（yy_user_identity.id），不能取 {@code userId}</li>
 *   <li>操作时间 / 状态在发布侧补齐，不能靠落库时间</li>
 *   <li>敏感参数不落明文，超长字段不撑爆请求体</li>
 *   <li>写入失败不能影响业务主流程</li>
 * </ol>
 */
class OperLogPublisherTest {

    private final OperLogServiceApi client = mock(OperLogServiceApi.class);

    private final OperLogPublisher publisher = new OperLogPublisher(client);

    @AfterEach
    void clearContext() {
        UserContextHolder.clear();
        MerchantContextHolder.clear();
    }

    @Test
    @DisplayName("操作人取 sid（不是 userId），并补齐类型、名称、商户与操作时间")
    void fillsOperatorFromContextUsingSid() {
        UserContextHolder.setUserInfo(UserInfo.builder()
                .sid(77L)
                .userId(1001L)
                .username("alice")
                .userType(2)
                .merchantId(9L)
                .build());
        // 请求入口会把登录态的商户号同步给商户边界（当前边界是审计归属的唯一来源）
        MerchantContextHolder.setMerchantId(9L);

        publisher.publish(OperLogMessage.builder()
                .module("product")
                .operation("创建商品")
                .build());

        OperLogMessage sent = captureSent();
        assertEquals(77L, sent.getOperatorId());
        assertEquals(2, sent.getOperatorType());
        assertEquals("alice", sent.getOperatorName());
        assertEquals(9L, sent.getMerchantId());
        assertEquals(OperLogMessage.STATUS_SUCCESS, sent.getStatus());
        assertNotNull(sent.getOperTime());
    }

    @Test
    @DisplayName("商户员工的商户归属以当前上下文为准，调用方无法写到别的商户")
    void forcesMerchantIdFromContext() {
        UserContextHolder.setUserInfo(UserInfo.builder().sid(77L).userType(2).merchantId(9L).build());
        MerchantContextHolder.setMerchantId(9L);

        publisher.publish(OperLogMessage.builder()
                .module("product")
                .operation("更新商品")
                .merchantId(999L)
                .build());

        assertEquals(9L, captureSent().getMerchantId());
    }

    @Test
    @DisplayName("调用方显式指定的操作时间与失败状态不被覆盖")
    void keepsExplicitTimeAndStatus() {
        LocalDateTime operTime = LocalDateTime.of(2026, 10, 1, 12, 30);

        publisher.publish(OperLogMessage.builder()
                .module("product")
                .operation("删除商品")
                .operTime(operTime)
                .status(OperLogMessage.STATUS_FAIL)
                .errorMsg("商品不存在")
                .build());

        OperLogMessage sent = captureSent();
        assertEquals(operTime, sent.getOperTime());
        assertEquals(OperLogMessage.STATUS_FAIL, sent.getStatus());
        assertEquals("商品不存在", sent.getErrorMsg());
        assertNull(sent.getOperatorId());
    }

    @Test
    @DisplayName("超长字段按上限截断，避免撑大请求体")
    void truncatesOversizedFields() {
        String longOperation = "x".repeat(300);
        String longParams = "p".repeat(OperLogLimits.PARAMS + 100);

        publisher.publish(OperLogMessage.builder()
                .module("product")
                .operation(longOperation)
                .params(longParams)
                .build());

        OperLogMessage sent = captureSent();
        assertEquals(OperLogLimits.OPERATION, sent.getOperation().length());
        assertTrue(sent.getOperation().endsWith("..."));
        assertEquals(OperLogLimits.PARAMS, sent.getParams().length());
    }

    @Test
    @DisplayName("basics 返回失败时只记日志，不抛异常")
    void doesNotFailWhenServerReturnsError() {
        // Result.error(...) 的 code 非 200，才能真正进入 isSuccess()==false 的失败分支
        when(client.record(any())).thenReturn(Result.error("basics 写入失败"));

        assertDoesNotThrow(() -> publisher.publish(OperLogMessage.builder()
                .module("product")
                .operation("创建商品")
                .build()));
        verify(client).record(any());
    }

    @Test
    @DisplayName("basics 不可用（Feign 抛异常）时不阻断业务")
    void doesNotFailWhenClientThrows() {
        when(client.record(any())).thenThrow(new RuntimeException("basics unavailable"));

        assertDoesNotThrow(() -> publisher.publish(OperLogMessage.builder()
                .module("product")
                .operation("创建商品")
                .build()));
    }

    @Test
    @DisplayName("未配置客户端时降级为只打日志，不抛异常")
    void doesNotFailWhenClientMissing() {
        OperLogPublisher noClientPublisher = new OperLogPublisher(null);

        assertDoesNotThrow(() -> noClientPublisher.publish(OperLogMessage.builder()
                .module("product")
                .operation("创建商品")
                .build()));
    }

    @Test
    @DisplayName("空消息直接忽略，不调用写入接口")
    void ignoresNullMessage() {
        publisher.publish(null);

        verify(client, never()).record(any());
    }

    @Test
    @DisplayName("参数中的密码、token 等敏感字段递归脱敏")
    void masksSensitiveParams() {
        String params = OperLogParams.of(Map.of(
                "username", "alice",
                "password", "P@ssw0rd",
                "authorization", Map.of("scheme", "Bearer", "value", "xyz"),
                "nested", Map.of("accessToken", "abc123", "list", List.of(Map.of("secret", "s3cr3t")))
        ));

        assertTrue(params.contains("\"username\":\"alice\""));
        assertTrue(params.contains("\"password\":\"******\""));
        assertTrue(params.contains("\"accessToken\":\"******\""));
        assertTrue(params.contains("\"secret\":\"******\""));
        assertTrue(!params.contains("P@ssw0rd"));
        assertTrue(!params.contains("abc123"));
        assertTrue(!params.contains("s3cr3t"));
        assertTrue(!params.contains("Bearer"));
    }

    private OperLogMessage captureSent() {
        ArgumentCaptor<OperLogMessage> captor = ArgumentCaptor.forClass(OperLogMessage.class);
        verify(client).record(captor.capture());
        return captor.getValue();
    }
}

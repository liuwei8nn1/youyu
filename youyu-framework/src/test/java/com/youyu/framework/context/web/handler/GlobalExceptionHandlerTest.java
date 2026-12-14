package com.youyu.framework.context.web.handler;

import com.youyu.common.exception.DomainException;
import com.youyu.common.model.Result;
import com.youyu.common.validator.ValidateException;
import com.youyu.framework.metrics.ApiErrorMetrics;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.BindException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.util.Set;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@link GlobalExceptionHandler} 的 HTTP 状态 / body code 映射测试。
 * <p>
 * 这里钉的是「协议契约」：同一类异常将来谁改动了状态码或业务码，这几条会立刻红。
 * 特别是不变量 —— 业务异常永远不产生 HTTP 5xx，403003（强制改密）永远不提升为 403。
 * <p>
 * 用 standalone MockMvc，不起 Spring 容器：I18N 没有 MessageSource，文案会退化成 key 本身，
 * 所以断言只看 code / status，不看中文文案。
 */
class GlobalExceptionHandlerTest {

    private SimpleMeterRegistry registry;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        registry = new SimpleMeterRegistry();
        DefaultListableBeanFactory beanFactory = new DefaultListableBeanFactory();
        beanFactory.registerSingleton("meterRegistry", registry);
        ApiErrorMetrics metrics = new ApiErrorMetrics(beanFactory.getBeanProvider(MeterRegistry.class));

        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        ReflectionTestUtils.setField(handler, "apiErrorMetrics", metrics);

        mockMvc = MockMvcBuilders.standaloneSetup(new ProbeController())
                .setControllerAdvice(handler)
                .build();
    }

    @Test
    @DisplayName("默认 DomainException（code=400）保持 HTTP 200，并记入 domain 指标")
    void domainDefaultStaysHttp200() throws Exception {
        mockMvc.perform(get("/probe/domain-default"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Result.BAD_REQUEST))
                .andExpect(jsonPath("$.message").value("库存不足"));

        assertEquals(1.0, sceneCount("domain"));
        // 兜底码 400 不进 business 维度，否则 TopN 会被垃圾值占满
        assertEquals(0.0, businessCount(Result.BAD_REQUEST));
    }

    @Test
    @DisplayName("白名单业务码提升为真实 HTTP 状态：429 / 401001 / 403002")
    void protocolCodesRaiseHttpStatus() throws Exception {
        mockMvc.perform(get("/probe/domain-429"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value(Result.TOO_MANY_REQUESTS));

        mockMvc.perform(get("/probe/domain-401"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(Result.UNAUTHORIZED));

        mockMvc.perform(get("/probe/domain-403"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(Result.PERMISSION_DENIED));

        // 状态码已经能表达的失败，不再记进 200 掩盖的指标（避免一错两曲线）
        assertEquals(0.0, sceneCount("domain"));
        assertEquals(0.0, businessCount(Result.TOO_MANY_REQUESTS));
    }

    @Test
    @DisplayName("403003 强制改密刻意不提升：HTTP 200 + 业务码，并进 business 下钻")
    void mustChangePasswordKeepsHttp200() throws Exception {
        mockMvc.perform(get("/probe/domain-must-change-password"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Result.MUST_CHANGE_PASSWORD));

        assertEquals(1.0, businessCount(Result.MUST_CHANGE_PASSWORD));
    }

    @Test
    @DisplayName("AssertParam / ValidateException 保持 HTTP 200 + body 400，并记 validation 指标")
    void parameterAssertionsStayHttp200() throws Exception {
        mockMvc.perform(get("/probe/illegal-argument"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Result.BAD_REQUEST))
                .andExpect(jsonPath("$.message").value("商品ID不能为空"));

        mockMvc.perform(get("/probe/validate-exception"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Result.BAD_REQUEST));

        assertEquals(2.0, sceneCount("validation"));
    }

    @Test
    @DisplayName("上传超限返回 413，而不是被兜底成 500")
    void maxUploadSizeReturns413() throws Exception {
        mockMvc.perform(get("/probe/upload-too-large"))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value("413"));
    }

    @Test
    @DisplayName("方法级 ConstraintViolationException 返回 400 + 具体字段文案")
    void constraintViolationReturns400() throws Exception {
        mockMvc.perform(get("/probe/constraint-violation"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(Result.BAD_REQUEST))
                .andExpect(jsonPath("$.message").value("用户名不能为空"));
    }

    @Test
    @DisplayName("校验 message 是未配置的 i18n key 时降级成通用文案，并记 i18n 缺失指标")
    void missingI18nKeyFallsBackAndIsCounted() throws Exception {
        mockMvc.perform(get("/probe/bind"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(Result.BAD_REQUEST))
                // I18N 无 MessageSource 时 msg() 原样返回 key，被识别成「漏配」后降级
                .andExpect(jsonPath("$.message").value("common.invalid.param"));

        assertEquals(1.0, registry.get(ApiErrorMetrics.I18N_MISSING_METRIC)
                .tag("key", "user.username.required").counter().count());
    }

    @Test
    @DisplayName("未预期异常返回 500 + 固定文案，不泄漏内部细节")
    void unexpectedExceptionReturns500WithFixedMessage() throws Exception {
        mockMvc.perform(get("/probe/unexpected"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("500"))
                .andExpect(jsonPath("$.message").value("common.server.error"))
                .andExpect(jsonPath("$.message", not(containsString("jdbc"))));
    }

    private double sceneCount(String type) {
        return registry.get(ApiErrorMetrics.ERROR_METRIC).tag("type", type).counter().count();
    }

    private double businessCount(String code) {
        return registry.find(ApiErrorMetrics.BUSINESS_ERROR_METRIC).tag("code", code).counter() == null
                ? 0.0
                : registry.get(ApiErrorMetrics.BUSINESS_ERROR_METRIC).tag("code", code).counter().count();
    }

    /**
     * 只用来把异常抛出来的探针端点：一个路径对应一条映射规则。
     */
    @RestController
    @RequestMapping("/probe")
    static class ProbeController {

        @GetMapping("/domain-default")
        Result<Void> domainDefault() {
            throw new DomainException("库存不足");
        }

        @GetMapping("/domain-429")
        Result<Void> domain429() {
            throw new DomainException(Result.TOO_MANY_REQUESTS, "请求过于频繁");
        }

        @GetMapping("/domain-401")
        Result<Void> domain401() {
            throw new DomainException(Result.UNAUTHORIZED, "未登录");
        }

        @GetMapping("/domain-403")
        Result<Void> domain403() {
            throw new DomainException(Result.PERMISSION_DENIED, "权限不足");
        }

        @GetMapping("/domain-must-change-password")
        Result<Void> domainMustChangePassword() {
            throw new DomainException(Result.MUST_CHANGE_PASSWORD, "必须先修改密码");
        }

        @GetMapping("/illegal-argument")
        Result<Void> illegalArgument() {
            throw new IllegalArgumentException("商品ID不能为空");
        }

        @GetMapping("/validate-exception")
        Result<Void> validateException() {
            throw new ValidateException("收货人姓名不能为空");
        }

        @GetMapping("/upload-too-large")
        Result<Void> uploadTooLarge() {
            throw new MaxUploadSizeExceededException(200L * 1024 * 1024);
        }

        @GetMapping("/constraint-violation")
        Result<Void> constraintViolation() {
            ConstraintViolation<?> violation = mock(ConstraintViolation.class);
            when(violation.getMessage()).thenReturn("用户名不能为空");
            throw new ConstraintViolationException(Set.of(violation));
        }

        @GetMapping("/bind")
        Result<Void> bind() throws BindException {
            BindException ex = new BindException(new Object(), "form");
            ex.reject("user.username.required", "user.username.required");
            throw ex;
        }

        @GetMapping("/unexpected")
        Result<Void> unexpected() {
            throw new IllegalStateException("jdbc:mysql://10.0.0.1:3306/youyu connection refused");
        }
    }
}
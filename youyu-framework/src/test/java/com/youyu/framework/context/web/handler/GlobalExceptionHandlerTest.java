package com.youyu.framework.context.web.handler;

import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.exception.GenericErrorCode;

import com.youyu.common.exception.AuthFailException;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.exception.ClientFaultException;
import com.youyu.common.exception.PermissionException;
import com.youyu.common.exception.RateLimitException;
import com.youyu.common.exception.RemoteFaultException;
import com.youyu.common.i18n.I18N;
import com.youyu.common.model.Result;
import com.youyu.framework.metrics.ApiErrorMetrics;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.ValidationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.BindException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.server.ResponseStatusException;

import java.util.Locale;
import java.util.Map;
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
 * {@link GlobalExceptionHandler} 的协议契约测试。
 * <p>
 * 钉的是「责任归属 → HTTP 状态」这张表，以及两条不变量：
 * <ul>
 *   <li>业务拒绝永远 200，不进 4xx 面板；</li>
 *   <li>错误响应里不出现内部细节（SQL / 类名 / key 以外的技术栈信息）。</li>
 * </ul>
 * 用 standalone MockMvc，只挂 {@link StaticMessageSource}：文案能真正解析，才能验证「key 在出口解析一次」。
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

        // 只配一条文案：用来同时验证「命中」和「缺失」两条路径
        StaticMessageSource messageSource = new StaticMessageSource();
        messageSource.addMessage("test.stock.short", Locale.SIMPLIFIED_CHINESE, "库存不足");
        messageSource.setUseCodeAsDefaultMessage(true);
        I18N.messageSource = messageSource;
        I18N.localeSupplier = () -> Locale.SIMPLIFIED_CHINESE;

        mockMvc = MockMvcBuilders.standaloneSetup(new ProbeController())
                .setControllerAdvice(handler)
                .build();
    }

    @AfterEach
    void tearDown() {
        // I18N 是静态入口，别把容器外的 MessageSource / Locale 留给其他测试
        I18N.messageSource = null;
        I18N.localeSupplier = LocaleContextHolder::getLocale;
    }

    @Test
    @DisplayName("业务拒绝：HTTP 200 + 业务码，文案在抛出时渲染，并记 fault/uri 指标")
    void businessFaultStaysHttp200() throws Exception {
        mockMvc.perform(get("/probe/business"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(GenericErrorCode.BUSINESS_FAILED.code()))
                .andExpect(jsonPath("$.message").value("库存不足"));

        assertEquals(1.0, maskedCount("business"));
        // 兜底码 400001 不进业务码维度，否则 TopN 会被垃圾值占满
        assertEquals(0, registry.find(ApiErrorMetrics.BUSINESS_ERROR_METRIC).tag("code", "400001").counters().size());
    }

    @Test
    @DisplayName("显式业务码：409001 冲突仍是 200，并进 code 下钻")
    void explicitBusinessCodeIsDrilledDown() throws Exception {
        mockMvc.perform(get("/probe/conflict"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(GenericErrorCode.CONFLICT.code()));

        assertEquals(1.0, registry.get(ApiErrorMetrics.BUSINESS_ERROR_METRIC).tag("code", GenericErrorCode.CONFLICT.code()).counter().count());
    }

    @Test
    @DisplayName("403003 强制改密刻意不提升为 403：它是员工首次登录的预期状态，不该污染 4xx 错误率")
    void mustChangePasswordKeepsHttp200() throws Exception {
        mockMvc.perform(get("/probe/must-change-password"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(GenericErrorCode.MUST_CHANGE_PASSWORD.code()));

        assertEquals(1.0, registry.get(ApiErrorMetrics.BUSINESS_ERROR_METRIC)
                .tag("code", GenericErrorCode.MUST_CHANGE_PASSWORD.code()).counter().count());
    }

    @Test
    @DisplayName("参数错误：HTTP 400（与 Spring 绑定类 400 同口径），不再用 200 掩盖")
    void clientFaultIsReal400() throws Exception {
        mockMvc.perform(get("/probe/client"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(GenericErrorCode.PARAM_INVALID.code()))
                .andExpect(jsonPath("$.message").value("库存不足"));

        // 有真实状态码，靠 http_server_requests 记，不再在本指标里重复一条
        assertEquals(0.0, maskedCount("client"));
    }

    @Test
    @DisplayName("限流：429 + ext 透传（前端靠 retryAfterSeconds 起倒计时）")
    void rateLimitIs429() throws Exception {
        mockMvc.perform(get("/probe/rate-limit"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value(GenericErrorCode.TOO_MANY_REQUESTS.code()))
                .andExpect(jsonPath("$.ext.retryAfterSeconds").value(60));
    }

    @Test
    @DisplayName("认证 / 权限：按异常类型给 401 / 403，不靠业务码白名单，body code 来自码表")
    void authAndPermissionUseType() throws Exception {
        mockMvc.perform(get("/probe/auth"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(GenericErrorCode.UNAUTHORIZED.code()));
        mockMvc.perform(get("/probe/permission"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(GenericErrorCode.PERMISSION_DENIED.code()));
    }

    @Test
    @DisplayName("ResponseStatusException：码表建模过的状态按码表给码和文案（404 → \"404\"，405 → \"405\"）")
    void responseStatusModeledUsesCodeTable() throws Exception {
        mockMvc.perform(get("/probe/response-status-404"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("404"))
                .andExpect(jsonPath("$.message").value(BaseI18nKey.COMMON_NOT_FOUND));
        mockMvc.perform(get("/probe/response-status-405"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("405"))
                .andExpect(jsonPath("$.message").value(BaseI18nKey.COMMON_METHOD_NOT_ALLOWED));
    }

    @Test
    @DisplayName("ResponseStatusException：码表未建模的状态（422）才镜像状态值，文案回落通用参数错误 key")
    void responseStatusUnmodeledMirrorsStatus() throws Exception {
        mockMvc.perform(get("/probe/response-status-422"))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value("422"))
                .andExpect(jsonPath("$.message").value(BaseI18nKey.COMMON_INVALID_PARAM));
    }

    @Test
    @DisplayName("远端透传：状态码 / 业务码 / 已渲染原文原样出，不查字典、不报 i18n 缺失")
    void remotePassthroughKeepsStatusAndLiteralMessage() throws Exception {
        mockMvc.perform(get("/probe/remote-passthrough"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("400101"))
                .andExpect(jsonPath("$.message").value("远端返回的原文"));

        assertEquals(0, registry.find(ApiErrorMetrics.I18N_MISSING_METRIC).counters().size());
    }

    @Test
    @DisplayName("远端业务失败透传：HTTP 200 + 远端业务码，按 business 口径记指标")
    void remoteBusinessPassthroughKeepsHttp200() throws Exception {
        mockMvc.perform(get("/probe/remote-business"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("409002"))
                .andExpect(jsonPath("$.message").value("远端库存不足"))
                .andExpect(jsonPath("$.ext.retryAfterSeconds").value(3));

        assertEquals(1.0, maskedCount("business"));
        assertEquals(1.0, registry.get(ApiErrorMetrics.BUSINESS_ERROR_METRIC)
                .tag("code", "409002").counter().count());
    }

    @Test
    @DisplayName("i18n key 缺失：返回 key 本身并上报指标，不静默降级成通用文案")
    void missingKeyIsReported() throws Exception {
        mockMvc.perform(get("/probe/missing-key"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("test.not.configured"));

        assertEquals(1.0, registry.get(ApiErrorMetrics.I18N_MISSING_METRIC)
                .tag("key", "test.not.configured").counter().count());
    }

    @Test
    @DisplayName("Hibernate 包装的校验异常：解包成业务异常，不让参数错误变成 500")
    void unwrapsValidationException() throws Exception {
        mockMvc.perform(get("/probe/wrapped-client"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(GenericErrorCode.PARAM_INVALID.code()));
    }

    @Test
    @DisplayName("校验器自身 bug（无业务异常可解包）：500，不再伪装成 400")
    void validatorBugIs500() throws Exception {
        mockMvc.perform(get("/probe/validator-bug"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value(GenericErrorCode.INTERNAL_ERROR.code()));
    }

    @Test
    @DisplayName("上传超限：413，而不是被兜底成 500")
    void maxUploadSizeReturns413() throws Exception {
        mockMvc.perform(get("/probe/upload-too-large"))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value("413"));
    }

    @Test
    @DisplayName("方法级 ConstraintViolationException：400 + 具体字段文案")
    void constraintViolationReturns400() throws Exception {
        mockMvc.perform(get("/probe/constraint-violation"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(GenericErrorCode.PARAM_INVALID.code()))
                .andExpect(jsonPath("$.message").value("用户名不能为空"));
    }

    @Test
    @DisplayName("@Valid 绑定失败：多条文案用 CRLF 拼接，不再把已解析文案当 key 二次解析")
    void bindExceptionKeepsMessages() throws Exception {
        mockMvc.perform(get("/probe/bind"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("用户名不能为空"));
    }

    @Test
    @DisplayName("未预期异常：500 + 固定文案，不泄漏内部细节")
    void unexpectedExceptionReturns500WithFixedMessage() throws Exception {
        mockMvc.perform(get("/probe/unexpected"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value(GenericErrorCode.INTERNAL_ERROR.code()))
                .andExpect(jsonPath("$.message", not(containsString("jdbc"))));
    }

    /** 按 fault 汇总（uri 是另一个维度，这里不关心具体路由） */
    private double maskedCount(String fault) {
        return registry.find(ApiErrorMetrics.ERROR_METRIC).tag("fault", fault).counters().stream()
                .mapToDouble(Counter::count)
                .sum();
    }

    /**
     * 一个路径对应一条映射规则。
     */
    @RestController
    @RequestMapping("/probe")
    static class ProbeController {

        @GetMapping("/business")
        Result<Void> business() {
            throw BusinessFaultException.of("test.stock.short");
        }

        @GetMapping("/conflict")
        Result<Void> conflict() {
            throw BusinessFaultException.withKey(GenericErrorCode.CONFLICT, "test.stock.short");
        }

        @GetMapping("/must-change-password")
        Result<Void> mustChangePassword() {
            throw BusinessFaultException.withKey(GenericErrorCode.MUST_CHANGE_PASSWORD, "test.stock.short");
        }

        @GetMapping("/client")
        Result<Void> client() {
            throw ClientFaultException.of("test.stock.short", 1);
        }

        @GetMapping("/rate-limit")
        Result<Void> rateLimit() {
            throw RateLimitException.of("test.stock.short").withExt(Map.of("retryAfterSeconds", 60));
        }

        @GetMapping("/auth")
        Result<Void> auth() {
            throw AuthFailException.of("test.stock.short");
        }

        @GetMapping("/permission")
        Result<Void> permission() {
            throw PermissionException.of("test.stock.short");
        }

        @GetMapping("/response-status-404")
        Result<Void> responseStatus404() {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "probe");
        }

        @GetMapping("/response-status-405")
        Result<Void> responseStatus405() {
            throw new ResponseStatusException(HttpStatus.METHOD_NOT_ALLOWED, "probe");
        }

        @GetMapping("/response-status-422")
        Result<Void> responseStatus422() {
            throw new ResponseStatusException(HttpStatus.valueOf(422), "probe");
        }

        @GetMapping("/missing-key")
        Result<Void> missingKey() {
            throw BusinessFaultException.of("test.not.configured");
        }

        @GetMapping("/remote-passthrough")
        Result<Void> remotePassthrough() {
            throw RemoteFaultException.passThrough(400, "400101", "远端返回的原文", null, null);
        }

        @GetMapping("/remote-business")
        Result<Void> remoteBusiness() {
            throw RemoteFaultException.passThrough(200, "409002", "远端库存不足",
                    Map.of("retryAfterSeconds", 3), null);
        }

        @GetMapping("/wrapped-client")
        Result<Void> wrappedClient() {
            throw new ValidationException(ClientFaultException.of("test.stock.short"));
        }

        @GetMapping("/validator-bug")
        Result<Void> validatorBug() {
            throw new ValidationException(new NullPointerException("npe in validator"));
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
            ex.reject("user.username.required", "用户名不能为空");
            throw ex;
        }

        @GetMapping("/unexpected")
        Result<Void> unexpected() {
            throw new IllegalStateException("jdbc:postgresql://10.0.0.1:5432/youyu connection refused");
        }
    }
}

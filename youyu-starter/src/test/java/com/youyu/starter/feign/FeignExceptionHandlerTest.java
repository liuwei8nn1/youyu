package com.youyu.starter.feign;

import feign.FeignException;
import feign.Request;
import feign.RequestTemplate;
import feign.MethodMetadata;
import com.youyu.common.exception.GenericErrorCode;
import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.i18n.I18N;
import com.youyu.starter.autoconfigure.feign.FeignExceptionAutoConfiguration;
import com.youyu.framework.context.web.handler.GlobalExceptionHandler;
import com.youyu.framework.metrics.ApiErrorMetrics;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.test.context.runner.ReactiveWebApplicationContextRunner;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.AnnotationAwareOrderComparator;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.appender.AbstractAppender;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class FeignExceptionHandlerTest {

    @Test
    void adviceHasHighestPrecedence() {
        Order order = FeignExceptionHandler.class.getAnnotation(Order.class);
        assertEquals(Ordered.HIGHEST_PRECEDENCE, order.value());
    }

    @Test
    void handlesExceptionWithoutRequestAndReturnsInternalError() {
        FeignException exception = mock(FeignException.class);
        when(exception.request()).thenReturn(null);
        when(exception.status()).thenReturn(503);
        when(exception.content()).thenReturn("downstream unavailable".getBytes(StandardCharsets.UTF_8));
        when(exception.getStackTrace()).thenReturn(new StackTraceElement[0]);

        MockHttpServletResponse response = new MockHttpServletResponse();
        var result = new FeignExceptionHandler().handleFeignException(exception, response);

        assertEquals(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, response.getStatus());
        assertEquals(GenericErrorCode.INTERNAL_ERROR.code(), result.getCode());
        assertEquals(I18N.resolve(BaseI18nKey.COMMON_SERVER_ERROR), result.getMessage());
    }

    @Test
    void logsMethodKeyAndUrlWithoutQuery() {
        MethodMetadata metadata = mock(MethodMetadata.class);
        when(metadata.configKey()).thenReturn("UserClient#getUser(Long)");
        RequestTemplate template = mock(RequestTemplate.class);
        when(template.methodMetadata()).thenReturn(metadata);
        Request request = mock(Request.class);
        when(request.httpMethod()).thenReturn(Request.HttpMethod.GET);
        when(request.requestTemplate()).thenReturn(template);
        when(request.url()).thenReturn("https://user.example/users/7?token=secret");

        FeignException exception = mock(FeignException.class);
        when(exception.request()).thenReturn(request);
        when(exception.status()).thenReturn(503);
        when(exception.content()).thenReturn("downstream unavailable".getBytes(StandardCharsets.UTF_8));
        when(exception.getStackTrace()).thenReturn(new StackTraceElement[0]);

        Logger logger = (Logger) LogManager.getLogger(FeignExceptionHandler.class);
        CapturingAppender appender = new CapturingAppender();
        appender.start();
        logger.addAppender(appender);
        Level previousLevel = logger.getLevel();
        logger.setLevel(Level.ERROR);
        try {
            new FeignExceptionHandler().handleFeignException(exception, new MockHttpServletResponse());
            String logged = appender.messages.getFirst();
            assertTrue(logged.contains("methodKey=UserClient#getUser(Long)"));
            assertTrue(logged.contains("url=https://user.example/users/7"));
            assertTrue(!logged.contains("token=secret"));
        } finally {
            logger.removeAppender(appender);
            logger.setLevel(previousLevel);
            appender.stop();
        }
    }

    @Test
    void truncatesLongBodiesAndFlattensNewlines() throws Exception {
        Method bodyOf = FeignExceptionHandler.class.getDeclaredMethod("bodyOf", byte[].class);
        bodyOf.setAccessible(true);
        String longBody = "x".repeat(9000) + "\r\nend";

        String loggedBody = (String) bodyOf.invoke(null, (Object) longBody.getBytes(StandardCharsets.UTF_8));

        assertTrue(loggedBody.endsWith("...(truncated)"));
        assertEquals(8192 + "...(truncated)".length(), loggedBody.length());
        assertTrue(!loggedBody.contains("\r") && !loggedBody.contains("\n"));
    }

    @Test
    void rootCauseSummaryKeepsNetworkFailureTypeAndTruncatesMessage() throws Exception {
        Throwable root = new java.net.SocketTimeoutException("timeout " + "x".repeat(800));
        Throwable wrapped = new RuntimeException("retry", root);

        Method rootCauseOf = FeignExceptionHandler.class.getDeclaredMethod("rootCauseOf", Throwable.class);
        Method causeMessageOf = FeignExceptionHandler.class.getDeclaredMethod("causeMessageOf", Throwable.class);
        rootCauseOf.setAccessible(true);
        causeMessageOf.setAccessible(true);

        assertEquals(root, rootCauseOf.invoke(null, wrapped));
        String message = (String) causeMessageOf.invoke(null, root);
        assertTrue(message.endsWith("...(truncated)"));
        assertTrue(message.length() < 540);
    }

    @Test
    void rootCauseTraversalStopsWhenCauseChainCycles() throws Exception {
        CyclicThrowable first = new CyclicThrowable("first");
        CyclicThrowable second = new CyclicThrowable("second");
        first.next = second;
        second.next = first;

        Method rootCauseOf = FeignExceptionHandler.class.getDeclaredMethod("rootCauseOf", Throwable.class);
        rootCauseOf.setAccessible(true);

        Object root = rootCauseOf.invoke(null, first);
        assertTrue(root == first || root == second);
    }

    @Test
    void autoConfigurationIsServletOnly() {
        ConditionalOnWebApplication condition = FeignExceptionAutoConfiguration.class
                .getAnnotation(ConditionalOnWebApplication.class);
        assertEquals(ConditionalOnWebApplication.Type.SERVLET, condition.type());
    }

    @Test
    void registersAdviceOnlyInServletContextAndKeepsItAheadOfGlobalAdvice() {
        new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(FeignExceptionAutoConfiguration.class))
                .withUserConfiguration(GlobalAdviceConfiguration.class)
                .run(context -> {
                    assertTrue(context.containsBean("feignExceptionHandler"));
                    var advice = new java.util.ArrayList<>(java.util.List.of(
                            context.getBean(FeignExceptionHandler.class),
                            context.getBean(GlobalExceptionHandler.class)));
                    AnnotationAwareOrderComparator.sort(advice);
                    assertTrue(advice.getFirst() instanceof FeignExceptionHandler);
                });

        new ReactiveWebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(FeignExceptionAutoConfiguration.class))
                .run(context -> assertTrue(context.getBeansOfType(FeignExceptionHandler.class).isEmpty()));
    }

    @Configuration(proxyBeanMethods = false)
    static class GlobalAdviceConfiguration {
        @Bean
        GlobalExceptionHandler globalExceptionHandler() {
            return new GlobalExceptionHandler();
        }

        @Bean
        ApiErrorMetrics apiErrorMetrics() {
            return mock(ApiErrorMetrics.class);
        }
    }

    private static final class CyclicThrowable extends RuntimeException {
        private Throwable next;

        private CyclicThrowable(String message) {
            super(message);
        }

        @Override
        public synchronized Throwable getCause() {
            return next;
        }
    }

    private static final class CapturingAppender extends AbstractAppender {
        private final java.util.List<String> messages = new java.util.ArrayList<>();

        private CapturingAppender() {
            super("FeignExceptionHandlerTest", null, null, true);
        }

        @Override
        public void append(LogEvent event) {
            messages.add(event.getMessage().getFormattedMessage());
        }
    }
}

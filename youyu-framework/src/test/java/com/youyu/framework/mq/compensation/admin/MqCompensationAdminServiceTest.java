package com.youyu.framework.mq.compensation.admin;

import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.exception.ClientFaultException;
import com.youyu.common.i18n.I18N;
import com.youyu.framework.mq.compensation.domain.repository.MessageCompensationAdminRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.StaticMessageSource;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * MqCompensationAdminService 单元测试
 * <p>
 * 重点：不存在属于「业务资源不存在」（404001，HTTP 200），与 DeadLetterAdminService 口径一致；
 * id 缺失才是参数错误（400 + 码 400）。
 */
class MqCompensationAdminServiceTest {

    @BeforeEach
    void setUp() {
        // 文案在抛出时渲染：装一个最小 MessageSource，才能验证参数确实被填进文案
        StaticMessageSource messageSource = new StaticMessageSource();
        messageSource.addMessage(BaseI18nKey.MQ_COMPENSATION_NOT_FOUND,
                Locale.SIMPLIFIED_CHINESE, "补偿记录不存在: {0}");
        I18N.messageSource = messageSource;
        LocaleContextHolder.setLocale(Locale.SIMPLIFIED_CHINESE);
    }

    @AfterEach
    void tearDown() {
        I18N.messageSource = null;
        LocaleContextHolder.resetLocaleContext();
    }

    @Test
    void detailMissingRecordShouldThrowBusinessResourceNotFound() {
        MessageCompensationAdminRepository repository = mock(MessageCompensationAdminRepository.class);
        when(repository.findById(5L, "demo-svc")).thenReturn(null);
        MqCompensationAdminService service = new MqCompensationAdminService(repository, "demo-svc");

        BusinessFaultException ex = assertThrows(BusinessFaultException.class, () -> service.detail(5L));
        assertEquals("404001", ex.code());
        assertEquals(200, ex.httpStatus());
        assertEquals("补偿记录不存在: 5", ex.getMessage());
    }

    @Test
    void detailNullIdShouldStillBeClientFault() {
        MessageCompensationAdminRepository repository = mock(MessageCompensationAdminRepository.class);
        MqCompensationAdminService service = new MqCompensationAdminService(repository, "demo-svc");

        ClientFaultException ex = assertThrows(ClientFaultException.class, () -> service.detail(null));
        assertEquals("400", ex.code());
        assertEquals(400, ex.httpStatus());
        assertTrue(ex.getMessage().contains("mq.compensation"));
    }
}
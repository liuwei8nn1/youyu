package com.youyu.framework.mq.compensation.admin;

import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.exception.ClientFaultException;
import com.youyu.framework.mq.compensation.domain.repository.MessageCompensationAdminRepository;
import org.junit.jupiter.api.Test;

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

    @Test
    void detailMissingRecordShouldThrowBusinessResourceNotFound() {
        MessageCompensationAdminRepository repository = mock(MessageCompensationAdminRepository.class);
        when(repository.findById(5L, "demo-svc")).thenReturn(null);
        MqCompensationAdminService service = new MqCompensationAdminService(repository, "demo-svc");

        BusinessFaultException ex = assertThrows(BusinessFaultException.class, () -> service.detail(5L));
        assertEquals("404001", ex.code());
        assertEquals(200, ex.httpStatus());
        assertEquals(BaseI18nKey.MQ_COMPENSATION_NOT_FOUND, ex.msgKey());
        assertEquals(5L, ex.args()[0]);
    }

    @Test
    void detailNullIdShouldStillBeClientFault() {
        MessageCompensationAdminRepository repository = mock(MessageCompensationAdminRepository.class);
        MqCompensationAdminService service = new MqCompensationAdminService(repository, "demo-svc");

        ClientFaultException ex = assertThrows(ClientFaultException.class, () -> service.detail(null));
        assertEquals("400", ex.code());
        assertEquals(400, ex.httpStatus());
        assertTrue(ex.msgKey().contains("mq.compensation"));
    }
}
package com.youyu.user.infrastructure.persistence.repository;

import com.youyu.common.exception.GenericErrorCode;
import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.i18n.I18N;
import com.youyu.common.model.Result;
import com.youyu.user.domain.model.Address;
import com.youyu.user.infrastructure.persistence.entity.AddressDO;
import com.youyu.user.infrastructure.persistence.mapper.AddressMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.MessageSource;
import org.springframework.dao.DuplicateKeyException;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * {@link AddressRepositoryImpl} 默认地址冲突处理
 * <p>
 * 「每人最多一个默认地址」靠 {@code uk_default_address_per_user}（生成列唯一索引）兜底。
 * 撞键只可能是并发抢默认，必须翻译成 409001 让前端提示刷新，
 * 不能把 {@code DuplicateKeyException} 直接抛到全局处理器变成 500。
 */
@ExtendWith(MockitoExtension.class)
class AddressRepositoryImplTest {

    private final MessageSource messageSource = mock(MessageSource.class);

    @Mock
    private AddressMapper addressMapper;

    @InjectMocks
    private AddressRepositoryImpl repository;

    @BeforeEach
    void setUp() {
        when(messageSource.getMessage(anyString(), any(), any(Locale.class))).thenReturn("数据已被他人更新");
        I18N.messageSource = messageSource;
    }

    @AfterEach
    void tearDown() {
        I18N.messageSource = null;
    }

    private static Address defaultAddress() {
        return Address.restore(null, 7L, "张三", "13800000000", "广东省", "深圳市",
                "南山区", "科技园 1 号", "518000", 1, "公司");
    }

    @Test
    @DisplayName("插入默认地址撞唯一键：翻成 409001 而不是 500")
    void saveTranslatesDuplicateKeyToConflict() {
        when(addressMapper.insert(any(AddressDO.class)))
                .thenThrow(new DuplicateKeyException("uk_default_address_per_user"));

        BusinessFaultException ex = assertThrows(BusinessFaultException.class, () -> repository.save(defaultAddress()));

        assertEquals(GenericErrorCode.CONFLICT.code(), ex.spec().code());
        // 异常里只放 key：文案由 GlobalExceptionHandler 在出口解析
        assertEquals(BaseI18nKey.COMMON_CONCURRENT_CONFLICT, ex.getMessage());
    }

    @Test
    @DisplayName("设默认地址撞唯一键：同样翻成 409001")
    void updateTranslatesDuplicateKeyToConflict() {
        when(addressMapper.updateById(any(AddressDO.class)))
                .thenThrow(new DuplicateKeyException("uk_default_address_per_user"));

        BusinessFaultException ex = assertThrows(BusinessFaultException.class, () -> repository.update(defaultAddress()));

        assertEquals(GenericErrorCode.CONFLICT.code(), ex.spec().code());
    }
}

package com.youyu.user.application.service;

import com.youyu.user.domain.model.Address;
import com.youyu.user.domain.repository.AddressRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserAddressQueryTest {

    @Mock private AddressRepository addressRepository;
    @InjectMocks private UserQueryApplicationService service;

    @Test
    void canSelectOwnNonDefaultAddress() {
        when(addressRepository.findById(10L)).thenReturn(Optional.of(addressOf(1L)));

        var dto = service.findAddress(1L, 10L).orElseThrow();

        assertEquals(10L, dto.getAddressId());
        assertEquals(1L, dto.getUserId());
        assertFalse(dto.getIsDefault());
        assertEquals("原地址", dto.getDetailAddress());
    }

    @Test
    void otherUsersAddressAndMissingAddressAreBothUnavailable() {
        when(addressRepository.findById(10L)).thenReturn(Optional.of(addressOf(2L)));
        assertTrue(service.findAddress(1L, 10L).isEmpty());

        when(addressRepository.findById(10L)).thenReturn(Optional.empty());
        assertTrue(service.findAddress(1L, 10L).isEmpty());
    }

    private Address addressOf(Long userId) {
        return Address.restore(10L, userId, "顾客", "13800138000", "浙江省", "杭州市", "西湖区",
                "原地址", "310000", 0, "公司");
    }
}

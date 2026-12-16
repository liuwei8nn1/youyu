package com.youyu.seckill.infrastructure.external.adapter;

import com.youyu.common.exception.GenericErrorCode;
import com.youyu.common.exception.RemoteFaultException;
import com.youyu.common.model.Result;
import com.youyu.product.api.client.ProductFeignClient;
import com.youyu.product.api.dto.ProductDetailDTO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductRepositoryImplTest {

    @Mock
    private ProductFeignClient productFeignClient;

    @InjectMocks
    private ProductRepositoryImpl repository;

    @Test
    void resourceNotFoundIsAnEmptyOptional() {
        when(productFeignClient.getProductDetail(1L))
                .thenReturn(Result.error(GenericErrorCode.RESOURCE_NOT_FOUND.code(), "商品不存在"));

        Optional<ProductDetailDTO> result = repository.findById(1L);

        assertFalse(result.isPresent());
    }

    @Test
    void otherBusinessFailuresArePassedThrough() {
        when(productFeignClient.getProductDetail(1L)).thenReturn(Result.error("409003", "商品不可售"));

        RemoteFaultException exception = assertThrows(RemoteFaultException.class, () -> repository.findById(1L));

        assertEquals("409003", exception.code());
        assertEquals(200, exception.httpStatus());
    }

    @Test
    void nullEnvelopeIsAServiceFault() {
        when(productFeignClient.getProductDetail(1L)).thenReturn(null);

        RemoteFaultException exception = assertThrows(RemoteFaultException.class, () -> repository.findById(1L));

        assertEquals(500, exception.httpStatus());
    }
}

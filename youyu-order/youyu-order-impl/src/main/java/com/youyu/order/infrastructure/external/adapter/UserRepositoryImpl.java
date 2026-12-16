package com.youyu.order.infrastructure.external.adapter;

import com.alibaba.csp.sentinel.annotation.SentinelResource;
import com.alibaba.csp.sentinel.slots.block.BlockException;
import com.youyu.common.exception.GenericErrorCode;
import com.youyu.common.exception.RemoteFaultException;
import com.youyu.common.exception.YouyuException;
import com.youyu.common.model.Result;
import com.youyu.order.domain.model.ShippingAddress;
import com.youyu.order.infrastructure.external.converter.ShippingAddressConverter;
import com.youyu.order.domain.repository.UserRepository;
import com.youyu.user.api.client.UserFeignClient;
import com.youyu.user.api.dto.AddressDTO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import jakarta.annotation.Resource;

/**
 * 用户仓储实现(基础设施层 - Adapter)
 * <p>
 * 职责:
 * 1. 实现领域层定义的 UserRepository 接口，隔离外部依赖。
 * 2. 封装对 UserFeignClient 的调用，并在本层处理熔断、限流与降级。
 * 3. DTO → Domain Object 转换(AddressDTO → ShippingAddress)。
 * <p>
 * 失败口径：依赖故障不会被当成「地址不存在」——只有 200 + 404001 才返回空，
 * 其它业务码继续抛 RemoteFaultException；非 2xx / 超时由全局 FeignException 处理器转 500。
 */
@Slf4j
@Repository
public class UserRepositoryImpl implements UserRepository {

    @Resource
    private UserFeignClient userFeignClient;

    @SentinelResource(
            value = "out:user",
            blockHandler = "fallback",
            fallback = "fallback"
    )
    @Override
    public Optional<ShippingAddress> findAddress(Long userId, Long addressId) {
        log.info("查询用户选定的收货地址，userId: {}", userId);

        Result<AddressDTO> result = userFeignClient.getAddress(userId, addressId);
        if (result == null) {
            log.error("用户地址服务返回空结果，userId: {}", userId);
            throw RemoteFaultException.serverFault(GenericErrorCode.INTERNAL_ERROR, null);
        }
        if (result.isSuccess()) {
            if (result.getData() == null) {
                return Optional.empty();
            }
            ShippingAddress shippingAddress = ShippingAddressConverter.INSTANCE.toDomain(result.getData());
            log.info("查询用户选定的收货地址成功，userId: {}, receiverName: {}",
                    userId, result.getData().getReceiverName());
            return Optional.of(shippingAddress);
        }
        // 只认「业务上不存在」：200 + 404001；其它业务失败继续抛出，不能吞成空
        if (GenericErrorCode.RESOURCE_NOT_FOUND.code().equals(result.getCode())) {
            log.warn("用户选定的收货地址不存在，userId: {}, addressId: {}", userId, addressId);
            return Optional.empty();
        }
        throw RemoteFaultException.passThrough(result);
    }

    /**
     * 降级处理方法（BlockHandler / Fallback 共用）。
     * <p>
     * 业务异常（含 200 + 业务码透传的 RemoteFaultException）必须原样抛出，不能包成 500；
     * 限流 / 熔断显式 503；其它技术异常落 500。
     */
    public Optional<ShippingAddress> fallback(Long userId, Long addressId, Throwable e) {
        if (e instanceof YouyuException ye) {
            throw ye;
        }
        if (e instanceof BlockException) {
            log.warn("查询用户地址被 Sentinel 限流/熔断，userId: {}", userId);
            throw RemoteFaultException.serverFault(GenericErrorCode.SERVICE_UNAVAILABLE, e);
        }
        throw new IllegalStateException("查询用户地址失败，userId=" + userId, e);
    }
}

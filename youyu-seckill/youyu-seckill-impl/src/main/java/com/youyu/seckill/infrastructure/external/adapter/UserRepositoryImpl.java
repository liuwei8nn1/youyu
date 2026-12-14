package com.youyu.seckill.infrastructure.external.adapter;

import com.youyu.seckill.domain.repository.UserRepository;
import com.youyu.user.api.client.UserFeignClient;
import com.youyu.user.api.dto.AddressDTO;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import com.youyu.common.exception.BusinessFaultException;

/** 经用户服务校验地址归属；调用故障直接抛出，不占用秒杀配额。 */
@Repository
public class UserRepositoryImpl implements UserRepository {

    @Resource
    private UserFeignClient userFeignClient;

    @Override
    public Optional<AddressDTO> findAddress(Long userId, Long addressId) {
        var result = userFeignClient.getAddress(userId, addressId);
        if (!result.isSuccess()) {
            throw BusinessFaultException.of(result.getMessage());
        }
        return Optional.ofNullable(result.getData());
    }
}

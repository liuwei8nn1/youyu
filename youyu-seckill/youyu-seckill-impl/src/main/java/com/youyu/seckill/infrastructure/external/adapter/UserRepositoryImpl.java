package com.youyu.seckill.infrastructure.external.adapter;

import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.exception.GenericErrorCode;
import com.youyu.common.exception.RemoteFaultException;
import com.youyu.common.model.Result;
import com.youyu.seckill.api.constant.SeckillI18nKey;
import com.youyu.seckill.domain.repository.UserRepository;
import com.youyu.user.api.client.UserFeignClient;
import com.youyu.user.api.dto.AddressDTO;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/** 经用户服务校验地址归属；调用故障直接抛出，不占用秒杀配额。 */
@Slf4j
@Repository
public class UserRepositoryImpl implements UserRepository {

    @Resource
    private UserFeignClient userFeignClient;

    @Override
    public Optional<AddressDTO> findAddress(Long userId, Long addressId) {
        Result<AddressDTO> result = userFeignClient.getAddress(userId, addressId);
        if (result == null) {
            throw RemoteFaultException.serverFault(GenericErrorCode.INTERNAL_ERROR, null);
        }
        if (!result.isSuccess()) {
            // 下游明确是「不存在」：映射成本地业务码 + key；其它业务失败继续抛出，不能都当「地址不存在」
            if (GenericErrorCode.RESOURCE_NOT_FOUND.code().equals(result.getCode())) {
                throw BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND,
                        SeckillI18nKey.SECKILL_ADDRESS_NOT_FOUND);
            }
            throw RemoteFaultException.passThrough(result);
        }
        return Optional.ofNullable(result.getData());
    }
}

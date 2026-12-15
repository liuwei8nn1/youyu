package com.youyu.seckill.infrastructure.external.adapter;

import com.youyu.common.exception.GenericErrorCode;
import com.youyu.seckill.domain.repository.UserRepository;
import com.youyu.seckill.api.constant.SeckillI18nKey;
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
            // 下游明确给出业务结论（地址不存在 / 非本人地址）：映射成本地 key，
            // 别把下游已解析的译文当成 msgKey 传——出口 resolve 查不到 key 会把译文原样兜底返回，
            // 且这条 key 永远进不了 i18n 缺失监控
            throw BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, SeckillI18nKey.SECKILL_ADDRESS_NOT_FOUND);
        }
        return Optional.ofNullable(result.getData());
    }
}

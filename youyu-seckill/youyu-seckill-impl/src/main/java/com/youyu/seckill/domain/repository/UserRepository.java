package com.youyu.seckill.domain.repository;

import com.youyu.user.api.dto.AddressDTO;

import java.util.Optional;

/** 用户地址查询端口。 */
public interface UserRepository {

    /** 只返回指定用户拥有的地址，不存在或归属不符返回空。 */
    Optional<AddressDTO> findAddress(Long userId, Long addressId);
}

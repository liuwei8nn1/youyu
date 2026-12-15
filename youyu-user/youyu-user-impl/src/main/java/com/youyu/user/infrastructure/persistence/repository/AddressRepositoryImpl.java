package com.youyu.user.infrastructure.persistence.repository;

import com.youyu.common.exception.GenericErrorCode;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.i18n.AssertBusiness;
import com.youyu.common.model.Result;
import com.youyu.user.domain.model.Address;
import com.youyu.user.domain.repository.AddressRepository;
import com.youyu.user.infrastructure.persistence.entity.AddressDO;
import com.youyu.user.infrastructure.persistence.mapper.AddressMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import jakarta.annotation.Resource;

@Repository
public class AddressRepositoryImpl implements AddressRepository {

    @Resource
    private AddressMapper addressMapper;
    @Override
    public void save(Address address) {
        AddressDO po = convertToPO(address);
        try {
            addressMapper.insert(po);
        } catch (DuplicateKeyException e) {
            // yy_address 唯一的唯一键是「每人一个默认地址」（uk_default_address_per_user），
            // 撞上它只可能是并发抢默认：先清后设的两步跨事务窗口被另一请求插了进来。
            // 不翻译的话前端看到的是 500，用户不知道重试就好
            AssertBusiness.failWithCode(GenericErrorCode.CONFLICT, BaseI18nKey.COMMON_CONCURRENT_CONFLICT);
        }
        address.setId(po.getId());
    }

    @Override
    public Optional<Address> findById(Long id) {
        AddressDO po = addressMapper.selectById(id);
        return Optional.ofNullable(po).map(this::convertToDomain);
    }

    @Override
    public List<Address> findByUserId(Long userId) {
        LambdaQueryWrapper<AddressDO> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(AddressDO::getUserId, userId)
               .orderByDesc(AddressDO::getIsDefault)
               .orderByDesc(AddressDO::getCreateTime);
        List<AddressDO> poList = addressMapper.selectList(wrapper);
        return poList.stream()
                .map(this::convertToDomain)
                .collect(Collectors.toList());
    }

    @Override
    public void update(Address address) {
        AddressDO po = convertToPO(address);
        try {
            addressMapper.updateById(po);
        } catch (DuplicateKeyException e) {
            // 同上：把「我设成默认」撞到「你已经有一个默认」翻译成业务冲突，而不是 500
            AssertBusiness.failWithCode(GenericErrorCode.CONFLICT, BaseI18nKey.COMMON_CONCURRENT_CONFLICT);
        }
    }

    @Override
    public void delete(Long id) {
        addressMapper.deleteById(id);
    }

    @Override
    public void cancelAllDefaultByUserId(Long userId) {
        LambdaUpdateWrapper<AddressDO> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(AddressDO::getUserId, userId)
               .set(AddressDO::getIsDefault, 0);
        addressMapper.update(null, wrapper);
    }

    @Override
    public Optional<Address> findDefaultByUserId(Long userId) {
        LambdaQueryWrapper<AddressDO> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(AddressDO::getUserId, userId)
               .eq(AddressDO::getIsDefault, 1)
               .last("LIMIT 1");
        AddressDO po = addressMapper.selectOne(wrapper);
        return Optional.ofNullable(po).map(this::convertToDomain);
    }

    private AddressDO convertToPO(Address domain) {
        AddressDO po = new AddressDO();
        po.setId(domain.getId());
        po.setUserId(domain.getUserId());
        po.setReceiverName(domain.getReceiverName());
        po.setReceiverPhone(domain.getReceiverPhone());
        po.setProvince(domain.getProvince());
        po.setCity(domain.getCity());
        po.setDistrict(domain.getDistrict());
        po.setDetailAddress(domain.getDetailAddress());
        po.setZipCode(domain.getZipCode());
        po.setIsDefault(domain.getIsDefault());
        po.setLabel(domain.getLabel());
        return po;
    }

    private Address convertToDomain(AddressDO po) {
        return Address.restore(
                po.getId(),
                po.getUserId(),
                po.getReceiverName(),
                po.getReceiverPhone(),
                po.getProvince(),
                po.getCity(),
                po.getDistrict(),
                po.getDetailAddress(),
                po.getZipCode(),
                po.getIsDefault(),
                po.getLabel()
        );
    }
}

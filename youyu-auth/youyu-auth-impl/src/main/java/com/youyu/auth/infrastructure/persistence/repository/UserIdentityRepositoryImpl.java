package com.youyu.auth.infrastructure.persistence.repository;

import java.util.List;
import java.util.Optional;

import com.youyu.auth.domain.model.UserIdentity;
import com.youyu.auth.domain.repository.UserIdentityRepository;
import com.youyu.auth.infrastructure.persistence.converter.UserIdentityConverter;
import com.youyu.auth.infrastructure.persistence.entity.UserIdentityDO;
import com.youyu.auth.infrastructure.persistence.mapper.UserIdentityMapper;
import com.youyu.framework.datasource.mybatis.BaseRepositoryImpl;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import org.springframework.stereotype.Repository;

/**
 * 用户身份仓储实现
 */
@Repository
public class UserIdentityRepositoryImpl extends BaseRepositoryImpl<UserIdentityDO, UserIdentityMapper, Long> implements UserIdentityRepository {

    private final UserIdentityConverter converter = UserIdentityConverter.getInstance();

    @Override
    public void save(UserIdentity userIdentity) {
        UserIdentityDO userIdentityDO = converter.toDO(userIdentity);
        baseDao.insert(userIdentityDO);
        // 回填ID
        userIdentity.setId(userIdentityDO.getId());
    }

    @Override
    public void update(UserIdentity userIdentity) {
        UserIdentityDO userIdentityDO = converter.toDO(userIdentity);
        baseDao.updateById(userIdentityDO);
    }

    @Override
    public Optional<UserIdentity> findById(Long id) {
        UserIdentityDO userIdentityDO = baseDao.selectById(id);
        return Optional.ofNullable(userIdentityDO)
                .map(converter::toDomain);
    }

    @Override
    public Optional<UserIdentity> findByUserIdAndType(Long id, Integer userType) {
        SmartQueryWrapper<UserIdentityDO> queryWrapper = new SmartQueryWrapper<UserIdentityDO>()
                .eq(UserIdentityDO.USER_ID, id)
                .eq(UserIdentityDO.USER_TYPE, userType);
        UserIdentityDO userIdentityDO = baseDao.selectOne(queryWrapper);
        return Optional.ofNullable(userIdentityDO)
                .map(converter::toDomain);
    }

    @Override
    public void delete(Long id) {
        baseDao.deleteById(id);
    }

    @Override
    public boolean existsByUsername(String username, Integer userType) {
        SmartQueryWrapper<UserIdentityDO> queryWrapper = new SmartQueryWrapper<UserIdentityDO>()
                .eq(UserIdentityDO.USERNAME, username)
                .eq(UserIdentityDO.USER_TYPE, userType);
        return baseDao.selectCount(queryWrapper) > 0;
    }

    @Override
    public Optional<UserIdentity> findByUsernameAndType(String username, Integer userType) {
        SmartQueryWrapper<UserIdentityDO> queryWrapper = new SmartQueryWrapper<UserIdentityDO>()
                .eq(UserIdentityDO.USERNAME, username)
                .eq(UserIdentityDO.USER_TYPE, userType);
        UserIdentityDO userIdentityDO = baseDao.selectOne(queryWrapper);
        return Optional.ofNullable(userIdentityDO)
                .map(converter::toDomain);
    }

    @Override
    public List<UserIdentity> findByIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        // 批量查询走 selectBatchIds：主键 IN，不受逻辑删除列影响
        return baseDao.selectBatchIds(ids).stream()
                .map(converter::toDomain)
                .toList();
    }

    @Override
    public List<Long> findIdsByUsernameLike(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return List.of();
        }
        SmartQueryWrapper<UserIdentityDO> queryWrapper = new SmartQueryWrapper<UserIdentityDO>()
                .like(UserIdentityDO.USERNAME, keyword.trim());
        return baseDao.selectList(queryWrapper).stream()
                .map(UserIdentityDO::getId)
                .toList();
    }

    @Override
    public List<UserIdentity> findByMerchantId(Long merchantId, Integer userType) {
        if (merchantId == null) {
            return List.of();
        }
        SmartQueryWrapper<UserIdentityDO> queryWrapper = new SmartQueryWrapper<UserIdentityDO>()
                .eq(UserIdentityDO.MERCHANT_ID, merchantId);
        if (userType != null) {
            queryWrapper.eq(UserIdentityDO.USER_TYPE, userType);
        }
        return baseDao.selectList(queryWrapper).stream()
                .map(converter::toDomain)
                .toList();
    }
}

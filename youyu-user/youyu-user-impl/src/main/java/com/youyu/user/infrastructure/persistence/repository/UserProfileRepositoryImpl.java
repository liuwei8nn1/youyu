package com.youyu.user.infrastructure.persistence.repository;

import com.youyu.framework.datasource.mybatis.*;
import com.youyu.user.domain.query.UserQuery;
import com.youyu.user.domain.model.UserProfile;
import com.youyu.user.domain.repository.UserProfileRepository;
import com.youyu.user.infrastructure.persistence.entity.UserProfileDO;
import com.youyu.user.infrastructure.persistence.mapper.UserProfileMapper;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Repository;

@Repository
public class UserProfileRepositoryImpl extends BaseRepositoryImpl<UserProfileDO, UserProfileMapper, Long> implements UserProfileRepository {

    @Override
    public void save(UserProfile userProfile) {
        UserProfileDO po = convertToPO(userProfile);
        baseDao.insert(po);
        userProfile.setId(po.getId());
    }

    @Override
    @Nullable
    public UserProfile findByIdentityId(Long identityId) {
        UserProfileDO po = selectOne(new SmartQueryWrapper<UserProfileDO>()
                .eq(UserProfileDO.IDENTITY_ID, identityId));
        return po == null ? null : convertToDomain(po);
    }

    @Override
    @Nullable
    public UserProfile findByUsername(String username) {
        UserProfileDO po = selectOne(new SmartQueryWrapper<UserProfileDO>()
                .eq(UserProfileDO.USERNAME, username));
        return po == null ? null : convertToDomain(po);
    }

    @Override
    @Nullable
    public UserProfile findByPhone(String phone) {
        UserProfileDO po = selectOne(new SmartQueryWrapper<UserProfileDO>()
                .eq(UserProfileDO.PHONE, phone));
        return po == null ? null : convertToDomain(po);
    }

    @Override
    @Nullable
    public UserProfile findByEmail(String email) {
        UserProfileDO po = selectOne(new SmartQueryWrapper<UserProfileDO>()
                .eq(UserProfileDO.EMAIL, email));
        return po == null ? null : convertToDomain(po);
    }

    @Override
    public void update(UserProfile userProfile) {
        UserProfileDO po = convertToPO(userProfile);
        baseDao.updateById(po);
    }

    @Override
    public void removeByIdentityId(Long identityId) {
        baseDao.delete(new SmartQueryWrapper<UserProfileDO>().eq(UserProfileDO.IDENTITY_ID, identityId));
    }

    @Override
    public Page<UserProfile> list(Page<Object> page, UserQuery userQuery) {
        Page<UserProfileDO> userProfileDOPage = this.selectPage(page, buildQueryWrapper(userQuery));
        return userProfileDOPage.convert(this::convertToDomain);
    }

    private SmartQueryWrapper<UserProfileDO> buildQueryWrapper(UserQuery userQuery) {
        return smartQueryWrapper()
                .eq(UserProfileDO.USERNAME, userQuery.getUsername());
    }

    @Override
    public long count(UserQuery userQuery) {
        return baseDao.selectCount(buildQueryWrapper(userQuery));
    }

    private UserProfileDO convertToPO(UserProfile domain) {
        UserProfileDO po = new UserProfileDO();
        po.setId(domain.getId());
        po.setIdentityId(domain.getIdentityId());
        po.setUsername(domain.getUsername());
        po.setNickname(domain.getNickname());
        po.setAvatar(domain.getAvatar());
        po.setEmail(domain.getEmail());
        po.setPhone(domain.getPhone());
        po.setGender(domain.getGender());
        po.setBirthday(domain.getBirthday());
        po.setSignature(domain.getSignature());
        return po;
    }

    private UserProfile convertToDomain(UserProfileDO po) {
        return UserProfile.restore(
                po.getId(),
                po.getIdentityId(),
                po.getUsername(),
                po.getNickname(),
                po.getAvatar(),
                po.getEmail(),
                po.getPhone(),
                po.getGender(),
                po.getBirthday(),
                po.getSignature(),
                po.getCreateTime(),
                po.getUpdateTime()
        );
    }
}

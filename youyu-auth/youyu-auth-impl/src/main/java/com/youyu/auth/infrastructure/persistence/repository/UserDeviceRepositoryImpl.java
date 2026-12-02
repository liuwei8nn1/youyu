package com.youyu.auth.infrastructure.persistence.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.youyu.auth.domain.model.UserDevice;
import com.youyu.auth.domain.repository.UserDeviceRepository;
import com.youyu.auth.infrastructure.persistence.converter.UserDeviceConverter;
import com.youyu.auth.infrastructure.persistence.entity.UserDeviceDO;
import com.youyu.auth.infrastructure.persistence.mapper.UserDeviceMapper;
import com.youyu.common.util.CollectionUtil;
import com.youyu.common.util.ObjUtil;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Repository;

/**
 * 用户设备仓储实现
 */
@Repository
public class UserDeviceRepositoryImpl implements UserDeviceRepository {

    @Resource
    private UserDeviceMapper userDeviceMapper;

    @Override
    public void save(UserDevice device) {
        UserDeviceDO entity = UserDeviceConverter.toEntity(device);
        if (entity.getId() == null) {
            userDeviceMapper.insert(entity);
            device.setId(entity.getId());
        } else {
            userDeviceMapper.updateById(entity);
        }
    }

    @Override
    public Optional<UserDevice> findByIdentityIdAndDeviceUniqueId(Long identityId, String deviceUniqueId) {
        SmartQueryWrapper<UserDeviceDO> wrapper = new SmartQueryWrapper<UserDeviceDO>()
                .eq(UserDeviceDO.IDENTITY_ID, identityId)
                .eq(UserDeviceDO.DEVICE_UNIQUE_ID, deviceUniqueId);
        UserDeviceDO entity = userDeviceMapper.selectOne(wrapper);
        return Optional.ofNullable(UserDeviceConverter.toDomain(entity));
    }

    @Override
    public Optional<UserDevice> findById(Long id) {
        UserDeviceDO entity = userDeviceMapper.selectById(id);
        return Optional.ofNullable(UserDeviceConverter.toDomain(entity));
    }

    @Override
    public List<UserDevice> findByIdentityIdOrderByLoginTimeDesc(Long identityId) {
        LambdaQueryWrapper<UserDeviceDO> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(UserDeviceDO::getIdentityId, identityId)
                .orderByDesc(UserDeviceDO::getLoginTime);
        List<UserDeviceDO> entities = userDeviceMapper.selectList(wrapper);
        return entities.stream()
                .map(UserDeviceConverter::toDomain)
                .collect(Collectors.toList());
    }

    @Override
    public List<UserDevice> findOnlineByIdentityId(Long identityId,Long excludeDeviceId) {
        SmartQueryWrapper<UserDeviceDO> wrapper = new SmartQueryWrapper<UserDeviceDO>()
                .eq(UserDeviceDO.IDENTITY_ID, identityId)
                .ne(UserDeviceDO.ID, excludeDeviceId)
                .eq(UserDeviceDO.STATUS, 1)
                .orderByDesc(UserDeviceDO.LOGIN_TIME);
        List<UserDeviceDO> entities = userDeviceMapper.selectList(wrapper);
        return CollectionUtil.toList(entities, UserDeviceConverter::toDomain);
    }

    @Override
    public void update(UserDevice device) {
        UserDeviceDO entity = UserDeviceConverter.toEntity(device);
        userDeviceMapper.updateById(entity);
    }

    @Override
    public void delete(Long id) {
        userDeviceMapper.deleteById(id);
    }

    @Override
    public void markOffline(Long identityId, Integer userType, Long deviceId) {        var updateWrapper = new UpdateWrapper<UserDeviceDO>()
                .set(UserDeviceDO.STATUS,0)
                .set(UserDeviceDO.UPDATE_TIME, LocalDateTime.now())
                .eq(UserDeviceDO.IDENTITY_ID,identityId)
                .eq(UserDeviceDO.USER_TYPE,userType)
                .eq(UserDeviceDO.ID,deviceId)
                ;
        userDeviceMapper.update(updateWrapper);
    }

    @Override
    public boolean isOnlineDevice(Long identityId, Long deviceId) {
        if (identityId == null || deviceId == null) {
            return false;
        }
        SmartQueryWrapper<UserDeviceDO> wrapper = new SmartQueryWrapper<UserDeviceDO>()
                .eq(UserDeviceDO.IDENTITY_ID, identityId)
                .eq(UserDeviceDO.ID, deviceId)
                .eq(UserDeviceDO.STATUS, 1);
        return userDeviceMapper.selectCount(wrapper) > 0;
    }

    @Override
    public Page<UserDevice> findOnlinePage(Page<?> page, List<Long> identityIds, Long identityId,
                                           List<String> clientTypes) {
        // identityIds 为空列表表示「按账号名筛选后无匹配」——直接短路返回空页，
        // 不能退化成「不限身份」，否则筛选条件会被静默忽略
        if (identityIds != null && identityIds.isEmpty()) {
            return new Page<>(page.getCurrent(), page.getSize(), 0);
        }
        SmartQueryWrapper<UserDeviceDO> wrapper = new SmartQueryWrapper<UserDeviceDO>()
                .eq(UserDeviceDO.STATUS, 1)
                .eq(UserDeviceDO.IDENTITY_ID, identityId)
                .in(identityIds != null, UserDeviceDO.IDENTITY_ID, identityIds)
                .in(clientTypes != null, UserDeviceDO.CLIENT_TYPE, clientTypes)
                .orderByDesc(UserDeviceDO.LOGIN_TIME);
        Page<UserDeviceDO> doPage = userDeviceMapper.selectPage(ObjUtil.castType(page), wrapper);
        Page<UserDevice> result = new Page<>(doPage.getCurrent(), doPage.getSize(), doPage.getTotal());
        result.setRecords(CollectionUtil.toList(doPage.getRecords(), UserDeviceConverter::toDomain));
        return result;
    }
}
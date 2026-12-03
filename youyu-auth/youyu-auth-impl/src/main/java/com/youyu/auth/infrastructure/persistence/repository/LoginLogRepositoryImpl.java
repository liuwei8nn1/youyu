package com.youyu.auth.infrastructure.persistence.repository;

import java.time.LocalDateTime;

import com.youyu.auth.domain.model.LoginLog;
import com.youyu.auth.domain.query.LoginLogQuery;
import com.youyu.auth.domain.repository.LoginLogRepository;
import com.youyu.auth.infrastructure.persistence.converter.LoginLogConverter;
import com.youyu.auth.infrastructure.persistence.entity.LoginLogDO;
import com.youyu.auth.infrastructure.persistence.mapper.LoginLogMapper;
import com.youyu.common.util.ObjUtil;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Repository;

/**
 * 登录日志仓储实现
 */
@Repository
public class LoginLogRepositoryImpl implements LoginLogRepository {

    @Resource
    private LoginLogMapper loginLogMapper;

    @Override
    public void save(LoginLog log) {
        loginLogMapper.insert(LoginLogConverter.toDO(log));
    }

    @Override
    public Page<LoginLog> findPage(Page<?> page, LoginLogQuery query) {
        SmartQueryWrapper<LoginLogDO> wrapper = new SmartQueryWrapper<LoginLogDO>()
                .like(LoginLogDO.USERNAME, query.username())
                .like(LoginLogDO.IP, query.ip())
                .eq(LoginLogDO.SUCCESS, query.success())
                .ge(LoginLogDO.LOGIN_TIME, query.startTime())
                .le(LoginLogDO.LOGIN_TIME, query.endTime())
                .orderByDesc(LoginLogDO.LOGIN_TIME);
        Page<LoginLogDO> doPage = loginLogMapper.selectPage(ObjUtil.castType(page), wrapper);
        // 原地替换元素：不新建 Page、不新建 list
        return doPage.transform(LoginLogConverter::toDomain);
    }

    @Override
    public long countFailures(Long identityId, String username, LocalDateTime since) {
        // 有身份按身份统计，没有身份（账号不存在）按登录名统计，两者不会同时为空
        SmartQueryWrapper<LoginLogDO> wrapper = new SmartQueryWrapper<LoginLogDO>()
                .eq(LoginLogDO.IDENTITY_ID, identityId)
                .eq(LoginLogDO.USERNAME, username)
                .eq(LoginLogDO.SUCCESS, Boolean.FALSE)
                .ge(LoginLogDO.LOGIN_TIME, since);
        return loginLogMapper.selectCount(wrapper);
    }
}

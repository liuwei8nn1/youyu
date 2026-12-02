package com.youyu.basics.infrastructure.operlog.persistence.repository;

import com.youyu.basics.domain.operlog.model.OperLog;
import com.youyu.basics.domain.operlog.query.OperLogQuery;
import com.youyu.basics.domain.operlog.repository.OperLogRepository;
import com.youyu.basics.infrastructure.operlog.persistence.converter.OperLogDOConverter;
import com.youyu.basics.infrastructure.operlog.persistence.entity.OperLogDO;
import com.youyu.basics.infrastructure.operlog.persistence.mapper.OperLogMapper;
import com.youyu.framework.datasource.mybatis.MerchantScopedRepositoryImpl;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import org.springframework.stereotype.Repository;

/**
 * 操作日志仓储实现。
 * <p>
 * 继承 {@link MerchantScopedRepositoryImpl}：商户员工查询自动限定
 * {@code merchant_id}，平台员工可见全平台；写入入口（OperLogApplicationService）已用
 * {@code MerchantContextHolder.runAsPlatform} 显式声明平台身份，
 * 保证无登录上下文的内部调用也能落库。
 */
@Repository
public class OperLogRepositoryImpl
        extends MerchantScopedRepositoryImpl<OperLogDO, OperLogMapper, Long>
        implements OperLogRepository {

    @Override
    public void save(OperLog operLog) {
        super.save(OperLogDOConverter.INSTANCE.toDO(operLog));
    }

    @Override
    public Page<OperLog> pageQuery(Page<?> page, OperLogQuery query) {
        Page<OperLogDO> doPage = this.selectPage(page, conditions(query)
                .orderByDesc(OperLogDO.OPER_TIME)
                .orderByDesc(OperLogDO.ID));
        return doPage.transform(OperLogDOConverter.INSTANCE::toModel);
    }

    @Override
    public long count(OperLogQuery query) {
        Long total = super.count(conditions(query));
        return total == null ? 0L : total;
    }

    private SmartQueryWrapper<OperLogDO> conditions(OperLogQuery query) {
        return new SmartQueryWrapper<OperLogDO>()
                .eq(OperLogDO.MODULE, query.getModule())
                .eq(OperLogDO.OPERATOR_ID, query.getOperatorId())
                .eq(OperLogDO.OPERATOR_TYPE, query.getOperatorType())
                .eq(OperLogDO.STATUS, query.getStatus())
                .eq(OperLogDO.IP, query.getIp())
                .between(OperLogDO.OPER_TIME, query.getStartTime(), query.getEndTime());
    }
}

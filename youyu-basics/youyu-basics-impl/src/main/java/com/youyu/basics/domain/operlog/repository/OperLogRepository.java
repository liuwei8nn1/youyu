package com.youyu.basics.domain.operlog.repository;

import com.youyu.basics.domain.operlog.model.OperLog;
import com.youyu.basics.domain.operlog.query.OperLogQuery;
import com.youyu.framework.datasource.mybatis.Page;

/**
 * 操作日志仓储接口（返回领域模型）。
 */
public interface OperLogRepository {

    /**
     * 写入一条操作日志。
     */
    void save(OperLog operLog);

    /**
     * 分页查询操作日志。
     * <p>
     * 商户边界由仓储实现（{@code MerchantScopedRepositoryImpl}）强制追加，
     * 应用层不需要也不允许自行拼接 {@code merchant_id} 条件。
     *
     * @param page  分页参数
     * @param query 查询条件
     * @return 日志列表
     */
    Page<OperLog> pageQuery(Page<?> page, OperLogQuery query);

    /**
     * 统计符合条件的日志条数（导出前做上限判断，商户边界同样由仓储层强制追加）。
     */
    long count(OperLogQuery query);
}

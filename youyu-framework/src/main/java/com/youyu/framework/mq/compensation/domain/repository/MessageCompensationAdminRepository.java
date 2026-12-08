package com.youyu.framework.mq.compensation.domain.repository;

import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.framework.mq.compensation.domain.model.CompensationStats;
import com.youyu.framework.mq.compensation.domain.model.MessageCompensationRecord;
import com.youyu.framework.mq.compensation.domain.query.CompensationQuery;

import java.util.List;

/**
 * MQ 消息补偿的运维扩展仓储接口
 * <p>
 * 与核心的 {@link MessageCompensationRepository} 拆开定义，原因：
 * 1. 统计与人工重置属于运维能力，不是补偿主流程的必需环节
 * 2. 业务方自定义 Repository 时可以不实现本接口，此时上层运维功能（自己写的 Controller）
 *    取不到这个 Bean，但补偿主流程不受影响
 * <p>
 * <b>框架不内置 HTTP 入口</b>：需要管理页面时，在业务服务里包一层 Controller
 * （鉴权、菜单、路由权限由业务侧统一处理）。
 * <p>
 * 框架默认由 {@code MybatisMessageCompensationRepository} 实现，
 * 自动配置类返回的是具体类型，因此可以按本接口类型直接注入。
 * <p>
 * 带 {@code serviceName} 的方法用于「多服务共用一张补偿表」的场景：
 * 管理端按服务名隔离查询与操作，路由到哪个服务就只允许看/动自己的记录。
 */
public interface MessageCompensationAdminRepository {

    /**
     * 按状态统计补偿记录数量
     *
     * @return 统计结果
     */
    CompensationStats stats();

    /**
     * 将"需人工介入"（status=3）的记录重置为待处理（status=0），并把重试次数清零
     * <p>
     * 用于故障恢复后重放存量失败消息。
     *
     * @param limit 本次最多重置多少条
     * @return 实际重置的记录数
     */
    int requeueFailed(int limit);

    /**
     * 按状态查询最近的补偿记录明细（运维排查用）
     *
     * @param status 状态值：0-待处理 1-处理中 2-成功 3-需人工介入
     * @param limit  最多返回条数
     * @return 按创建时间升序的记录列表
     */
    List<MessageCompensationRecord> findByStatus(int status, int limit);

    // ==================== 按服务隔离的运维能力 ====================

    /**
     * 按服务名统计补偿记录数量。
     */
    CompensationStats statsByService(String serviceName);

    /**
     * 按服务名分页查询补偿记录（列表不返回 messageBody，避免大字段拖慢列表）。
     *
     * @param serviceName 服务名（必填）
     * @param query       筛选条件（可空字段不参与过滤）
     * @param page        分页参数
     */
    Page<MessageCompensationRecord> pageQuery(String serviceName, CompensationQuery query, Page<?> page);

    /**
     * 按服务名 + 主键查询单条记录（含消息体）。
     *
     * @return 不存在或不属于该服务时返回 null
     */
    MessageCompensationRecord findById(Long id, String serviceName);

    /**
     * 将指定服务下"需人工介入"（status=3）的记录重置为待处理，并把重试次数清零。
     *
     * @param serviceName 服务名（必填）
     * @param limit       本次最多重置多少条（上限 500）
     */
    int requeueFailed(String serviceName, int limit);

    /**
     * 将指定服务下的单条失败记录重置为待处理。
     *
     * @return 影响行数：0 表示记录不存在、不属于该服务或已不是失败状态
     */
    int requeueById(Long id, String serviceName);
}

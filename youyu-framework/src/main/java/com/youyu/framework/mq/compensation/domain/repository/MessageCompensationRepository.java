package com.youyu.framework.mq.compensation.domain.repository;

import com.youyu.framework.mq.compensation.domain.model.MessageCompensationRecord;

import java.time.Duration;
import java.util.List;

/**
 * MQ 消息补偿仓储接口
 * <p>
 * 注意：各微服务需要实现此接口，提供具体的 Mapper 实现
 */
public interface MessageCompensationRepository {

    /**
     * 保存补偿记录
     *
     * @param record 补偿记录
     */
    void save(MessageCompensationRecord record);

    /**
     * 更新补偿记录
     *
     * @param record 补偿记录
     */
    void update(MessageCompensationRecord record);

    /**
     * 乐观抢占一条记录：仅当它在库中仍处于 expectedStatus 时，才置为"处理中"
     * <p>
     * 必须由实现方使用<b>单条带状态条件的 UPDATE</b>（{@code UPDATE ... SET status = 1 WHERE id = ? AND status = ?}）
     * 完成，不能用"先查后改"：分布式下多个实例可能同时读到同一条记录，只有影响行数为 1 的那个抢到。
     *
     * @param id              记录主键
     * @param expectedStatus  期望的当前状态（即扫描时读到的状态）
     * @return true 表示本调用方成功抢占，可以继续重发；false 表示已被其他实例/线程处理，必须跳过
     */
    boolean markAsProcessing(Long id, int expectedStatus);

    /**
     * 查询需要重试的补偿记录
     * <p>
     * 查询条件：
     * 1. status = 0 (待处理) 且 next_retry_time <= now()
     * 2. 或 status = 1 (处理中) 但 update_time 已超过 processingTimeout（崩溃回收）
     * 3. 按创建时间升序排列
     *
     * @param limit 限制数量
     * @return 补偿记录列表
     */
    List<MessageCompensationRecord> findPendingCompensations(int limit);

    /**
     * 查询需要重试的补偿记录（带"处理中"超时回收）
     * <p>
     * 默认实现只委派给 {@link #findPendingCompensations(int)}，
     * 因此业务方自定义的 Repository 实现无需修改即可继续编译，只是不具备回收能力。
     * 需要回收能力请覆写本方法。
     *
     * @param limit                限制数量
     * @param processingTimeout    "处理中"记录的超时阈值；为 null 或零/负值表示不回收
     * @return 补偿记录列表
     */
    default List<MessageCompensationRecord> findPendingCompensations(int limit, Duration processingTimeout) {
        return findPendingCompensations(limit);
    }

    /**
     * 按服务名查询需要重试的补偿记录（多服务共用一张表时必须使用）。
     * <p>
     * 默认实现忽略 serviceName、委派给 {@link #findPendingCompensations(int, Duration)}，
     * 以便业务自定义 Repository 无需修改即可编译；但共用一张表时，
     * <b>必须覆写本方法</b>，否则每个服务的补偿任务都会捞到其他服务的消息。
     */
    default List<MessageCompensationRecord> findPendingCompensations(String serviceName, int limit,
                                                                     Duration processingTimeout) {
        return findPendingCompensations(limit, processingTimeout);
    }

    /**
     * 根据消息ID查询补偿记录
     *
     * @param messageId 消息ID
     * @return 补偿记录，不存在返回 null；极端脏数据下取多条中最早的一条，保证结果确定
     */
    MessageCompensationRecord findByMessageId(String messageId);

    /**
     * 按主键物理删除记录
     * <p>
     * 严格模式（{@code sendStrict}）发送成功后调用：预写记录使命完成即删，
     * 不像普通补偿记录那样标记 status=2 保留。物理删除意味着严格模式的
     * "发送成功"不可追溯（追溯靠应用日志 / broker 侧记录）。
     *
     * @param id 记录主键
     */
    void deleteById(Long id);
}

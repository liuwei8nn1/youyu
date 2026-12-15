package com.youyu.framework.mq.enhancer.dlq;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 死信记录仓储接口。
 * <p>
 * 所有查询都按 {@code service_name} 隔离：多个服务共用一张死信表时，
 * 每个服务只能看到/操作自己产生的记录。
 */
public interface DeadLetterRepository {

    /** 插入一条，返回回填后的主键 id */
    Long save(DeadLetterRecord record);

    /** 按 ID 查询（限定服务） */
    Optional<DeadLetterRecord> findById(Long id, String serviceName);

    /** 查当前服务下所有待处理记录 */
    List<DeadLetterRecord> findPending(String serviceName, int limit);

    /** 分页条件查询（限定服务） */
    PageResult<DeadLetterRecord> findByCondition(
            String serviceName, DeadLetterQuery query, int page, int size);

    /** 更新 */
    void update(DeadLetterRecord record);

    /** 按 ID 删除（限定服务），返回影响行数 */
    int deleteById(Long id, String serviceName);

    /** 清理 N 天前的某状态记录 */
    int deleteOlderThan(LocalDateTime before, List<Integer> statuses);

    /** 按状态统计（限定服务） */
    java.util.Map<Integer, Long> countByStatus(String serviceName);

    /**
     * 分页结果
     */
    record PageResult<T>(long total, List<T> records) {}
}

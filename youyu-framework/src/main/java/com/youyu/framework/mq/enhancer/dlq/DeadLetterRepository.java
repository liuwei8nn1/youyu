package com.youyu.framework.mq.enhancer.dlq;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 死信记录仓储接口
 */
public interface DeadLetterRepository {

    /** 插入一条 */
    void save(DeadLetterRecord record);

    /** 按 ID 查询 */
    Optional<DeadLetterRecord> findById(Long id);

    /** 按 topic 查待处理 */
    List<DeadLetterRecord> findPendingByTopic(String topic, int limit);

    /** 查所有待处理 */
    List<DeadLetterRecord> findPending(int limit);

    /** 分页条件查询 */
    PageResult<DeadLetterRecord> findByCondition(
            String topic, Integer status,
            LocalDateTime from, LocalDateTime to,
            int page, int size);

    /** 更新 */
    void update(DeadLetterRecord record);

    /** 按 ID 删除 */
    void deleteById(Long id);

    /** 清理 N 天前的某状态记录 */
    int deleteOlderThan(LocalDateTime before, List<Integer> statuses);

    /**
     * 分页结果
     */
    record PageResult<T>(long total, List<T> records) {}
}

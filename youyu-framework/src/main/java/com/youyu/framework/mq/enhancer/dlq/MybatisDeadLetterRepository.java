package com.youyu.framework.mq.enhancer.dlq;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.framework.mq.enhancer.dlq.persistence.entity.DeadLetterDO;
import com.youyu.framework.mq.enhancer.dlq.persistence.mapper.DeadLetterMapper;
import org.springframework.beans.BeanUtils;

import static com.youyu.framework.mq.enhancer.dlq.persistence.entity.DeadLetterDO.*;

/**
 * 死信仓储 MyBatis-Plus 实现
 * <p>
 * 表名：DO 上写默认表名，配置了 {@code youyu.mq.dlq.table-name} 时
 * 由 {@code DynamicTableNameInnerInterceptor} 按 starter 注册的映射替换。
 * <p>
 * 所有查询都按 {@code service_name} 隔离：多个服务共用一张死信表时，
 * 每个服务只能看到/操作自己产生的记录。
 */
public class MybatisDeadLetterRepository implements DeadLetterRepository {

    private final DeadLetterMapper mapper;

    /** 列表查询不取 payload / headers / 堆栈，避免大字段拖慢分页 */
    private static final String[] LIST_COLUMNS = {
        ID, MESSAGE_ID, SERVICE_NAME, TOPIC, TAG, MESSAGE_KEY, CONSUMER_GROUP,
        FINAL_RETRY_COUNT, LAST_ERROR_MESSAGE, MQ_BACKEND, SOURCE_TYPE, DEAD_AT, STATUS,
        REPLAYED_AT, REPLAY_BY, CREATE_TIME, UPDATE_TIME
    };

    public MybatisDeadLetterRepository(DeadLetterMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public Long save(DeadLetterRecord record) {
        DeadLetterDO recordDO = toDO(record);
        if (mapper.insert(recordDO) != 1) {
            throw new IllegalStateException("死信记录写入失败，messageId=" + record.getMessageId());
        }
        // MyBatis-Plus 会把自增主键回填到 DO；同步回领域模型并返回，供投递失败快照后续物理删除。
        record.setId(recordDO.getId());
        return recordDO.getId();
    }

    @Override
    public Optional<DeadLetterRecord> findById(Long id, String serviceName) {
        if (id == null || serviceName == null || serviceName.isBlank()) {
            return Optional.empty();
        }
        DeadLetterDO recordDO = mapper.selectOne(new QueryWrapper<DeadLetterDO>()
            .eq(ID, id)
            .eq(SERVICE_NAME, serviceName));
        return Optional.ofNullable(recordDO).map(MybatisDeadLetterRepository::toRecord);
    }

    @Override
    public List<DeadLetterRecord> findPending(String serviceName, int limit) {
        if (serviceName == null || serviceName.isBlank()) {
            return List.of();
        }
        QueryWrapper<DeadLetterDO> wrapper = new QueryWrapper<DeadLetterDO>()
            .eq(SERVICE_NAME, serviceName)
            .eq(STATUS, DeadLetterRecord.STATUS_PENDING)
            .orderByAsc(DEAD_AT)
            // limit 来自内部重放上限（受控值），直接内联 LIMIT，避免依赖分页插件装配
            .last("LIMIT " + limit);
        return mapper.selectList(wrapper).stream()
            .map(MybatisDeadLetterRepository::toRecord)
            .toList();
    }

    @Override
    public PageResult<DeadLetterRecord> findByCondition(
            String serviceName, DeadLetterQuery query, int page, int size) {

        QueryWrapper<DeadLetterDO> wrapper = new QueryWrapper<DeadLetterDO>()
            .eq(SERVICE_NAME, serviceName);
        if (query != null) {
            if (query.getStatus() != null) {
                wrapper.eq(STATUS, query.getStatus());
            }
            if (hasText(query.getSourceType())) {
                wrapper.eq(SOURCE_TYPE, query.getSourceType().trim());
            }
            if (hasText(query.getTopic())) {
                wrapper.like(TOPIC, query.getTopic().trim());
            }
            if (hasText(query.getKeyword())) {
                String keyword = query.getKeyword().trim();
                wrapper.and(w -> w.like(MESSAGE_ID, keyword).or().like(MESSAGE_KEY, keyword));
            }
            if (query.getStartTime() != null) {
                wrapper.ge(DEAD_AT, query.getStartTime());
            }
            if (query.getEndTime() != null) {
                wrapper.le(DEAD_AT, query.getEndTime());
            }
        }

        // count 由分页插件自动执行（按 DbType 生成方言 SQL）
        Page<DeadLetterDO> mpPage = new Page<>(Math.max(page, 1), size);
        mapper.selectPage(mpPage, wrapper.select(LIST_COLUMNS).orderByDesc(DEAD_AT, ID));

        return new PageResult<>(mpPage.getTotal(), mpPage.getRecords().stream()
            .map(MybatisDeadLetterRepository::toRecord)
            .toList());
    }

    /**
     * updateById 默认跳过 null 字段。
     * 死信的状态迁移（markReplayed / markFailed / markIgnored）记录都来自 findById 全字段加载，
     * 字段要么保持原值、要么从 null 变为非 null，跳过 null 与全列 UPDATE 结果等价，
     * 还避免了大字段（payload / headers / 堆栈）被误清空。
     */
    @Override
    public void update(DeadLetterRecord record) {
        mapper.updateById(toDO(record));
    }

    @Override
    public int deleteById(Long id, String serviceName) {
        if (id == null || serviceName == null || serviceName.isBlank()) {
            return 0;
        }
        return mapper.delete(new QueryWrapper<DeadLetterDO>()
            .eq(ID, id)
            .eq(SERVICE_NAME, serviceName));
    }

    @Override
    public int deleteOlderThan(LocalDateTime before, List<Integer> statuses) {
        if (statuses == null || statuses.isEmpty()) {
            return 0;
        }
        return mapper.delete(new QueryWrapper<DeadLetterDO>()
            .lt(DEAD_AT, before)
            .in(STATUS, statuses));
    }

    @Override
    public Map<Integer, Long> countByStatus(String serviceName) {
        if (serviceName == null || serviceName.isBlank()) {
            return Map.of();
        }
        QueryWrapper<DeadLetterDO> wrapper = new QueryWrapper<DeadLetterDO>()
            .select(STATUS, "COUNT(*) AS cnt")
            .eq(SERVICE_NAME, serviceName)
            .groupBy(STATUS);
        return mapper.selectMaps(wrapper).stream()
            .filter(row -> row.get(STATUS) != null && row.get("cnt") != null)
            .collect(Collectors.toMap(
                row -> ((Number) row.get(STATUS)).intValue(),
                row -> ((Number) row.get("cnt")).longValue()));
    }

    // ==================== 领域模型 ↔ DO ====================

    private static DeadLetterDO toDO(DeadLetterRecord record) {
        DeadLetterDO recordDO = new DeadLetterDO();
        BeanUtils.copyProperties(record, recordDO);
        return recordDO;
    }

    private static DeadLetterRecord toRecord(DeadLetterDO recordDO) {
        DeadLetterRecord record = new DeadLetterRecord();
        BeanUtils.copyProperties(recordDO, record);
        return record;
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}

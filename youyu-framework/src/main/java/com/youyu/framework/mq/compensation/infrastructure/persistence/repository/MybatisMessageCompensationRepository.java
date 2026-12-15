package com.youyu.framework.mq.compensation.infrastructure.persistence.repository;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.framework.mq.compensation.domain.model.CompensationStats;
import com.youyu.framework.mq.compensation.domain.model.MessageCompensationRecord;
import com.youyu.framework.mq.compensation.domain.query.CompensationQuery;
import com.youyu.framework.mq.compensation.domain.repository.MessageCompensationAdminRepository;
import com.youyu.framework.mq.compensation.domain.repository.MessageCompensationRepository;
import com.youyu.framework.mq.compensation.infrastructure.persistence.entity.MessageCompensationDO;
import com.youyu.framework.mq.compensation.infrastructure.persistence.mapper.MessageCompensationMapper;
import org.springframework.beans.BeanUtils;

import static com.youyu.framework.mq.compensation.infrastructure.persistence.entity.MessageCompensationDO.*;

/**
 * MQ 消息补偿仓储 MyBatis-Plus 实现
 * <p>
 * 同时实现运维扩展接口 {@link MessageCompensationAdminRepository}，
 * 为业务自己封装的运维功能提供统计与人工重置能力。
 * <p>
 * 表名：DO 上写默认表名，配置了 {@code youyu.mq.compensation.table-name} 时
 * 由 {@code DynamicTableNameInnerInterceptor} 按 starter 注册的映射替换。
 */
public class MybatisMessageCompensationRepository implements MessageCompensationRepository,
        MessageCompensationAdminRepository {

    private final MessageCompensationMapper mapper;

    /** 分页列表不取 message_body：单个消息体可能很大，详情页再按需加载 */
    private static final String[] LIST_COLUMNS = {
        ID, MESSAGE_ID, SERVICE_NAME, TOPIC, TAG, MESSAGE_KEY,
        RETRY_COUNT, MAX_RETRY_COUNT, STATUS, RECORD_TYPE, DELAY_MILLIS, ERROR_MESSAGE,
        NEXT_RETRY_TIME, CREATE_TIME, UPDATE_TIME
    };

    public MybatisMessageCompensationRepository(MessageCompensationMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public void save(MessageCompensationRecord record) {
        MessageCompensationDO row = toDO(record);
        if (mapper.insert(row) != 1 || row.getId() == null) {
            throw new IllegalStateException("MQ 补偿记录写入失败或未返回主键，messageId=" + record.getMessageId());
        }
        // 提交回调使用数据库生成的主键抢占和删除本次预写记录。
        record.setId(row.getId());
    }

    /**
     * 严格模式发送成功后的物理删除（{@code BaseMapper.deleteById} 按主键 DELETE）
     */
    @Override
    public void deleteById(Long id) {
        mapper.deleteById(id);
    }

    /**
     * 按领域状态机涉及的 5 个字段做定向更新
     * <p>
     * 不用 updateById：error_message / next_retry_time 允许被显式写 null，
     * updateById 默认跳过 null 字段，语义不同。
     */
    @Override
    public void update(MessageCompensationRecord record) {
        mapper.update(null, new UpdateWrapper<MessageCompensationDO>()
            .set(STATUS, record.getStatus())
            .set(ERROR_MESSAGE, record.getErrorMessage())
            .set(RETRY_COUNT, record.getRetryCount())
            .set(NEXT_RETRY_TIME, record.getNextRetryTime())
            .set(UPDATE_TIME, record.getUpdateTime())
            .eq(ID, record.getId()));
    }

    /**
     * 乐观抢占：单条带状态条件的 UPDATE，影响行数为 1 才算抢到
     * <p>
     * 分布式锁的租约到期后其他实例可能进入同一批扫描，本方法是防止同一条消息被重发两次的最后一道屏障。
     */
    @Override
    public boolean markAsProcessing(Long id, int expectedStatus) {
        return mapper.update(null, new UpdateWrapper<MessageCompensationDO>()
            .set(STATUS, MessageCompensationRecord.STATUS_PROCESSING)
            .set(UPDATE_TIME, LocalDateTime.now())
            .eq(ID, id)
            .eq(STATUS, expectedStatus)) > 0;
    }

    /**
     * 单参数版本：不做"处理中"超时回收
     */
    @Override
    public List<MessageCompensationRecord> findPendingCompensations(int limit) {
        return findPendingCompensations(limit, null);
    }

    /**
     * 查询待补偿记录（含崩溃回收）
     * <p>
     * 两类记录会被取到：
     * 1. status=0 且 next_retry_time 已到点（或为空）
     * 2. status=1 但 update_time 早于截止时间的——上一轮补偿任务拉到后未写完状态
     *    （进程重启/崩溃），不回收就会永久卡在"处理中"
     */
    @Override
    public List<MessageCompensationRecord> findPendingCompensations(int limit, Duration processingTimeout) {
        return findPendingCompensations(null, limit, processingTimeout);
    }

    /**
     * 扫描待补偿记录（可按服务名隔离）。
     * <p>
     * 多个服务共用一个库/表时必须带 serviceName：否则每个服务的补偿任务都会捞到
     * 其他服务的消息，用错误的模板/上下文去重发。
     */
    @Override
    public List<MessageCompensationRecord> findPendingCompensations(String serviceName, int limit,
                                                                    Duration processingTimeout) {
        boolean scoped = serviceName != null && !serviceName.isBlank();
        boolean recycle = processingTimeout != null && !processingTimeout.isZero() && !processingTimeout.isNegative();
        LocalDateTime now = LocalDateTime.now();

        QueryWrapper<MessageCompensationDO> wrapper = new QueryWrapper<>();
        if (scoped) {
            wrapper.eq(SERVICE_NAME, serviceName);
        }
        if (recycle) {
            LocalDateTime processingDeadline = now.minus(processingTimeout);
            wrapper.and(w -> w
                .and(x -> x.eq(STATUS, MessageCompensationRecord.STATUS_PENDING)
                    .and(y -> y.isNull(NEXT_RETRY_TIME).or().le(NEXT_RETRY_TIME, now)))
                .or(x -> x.eq(STATUS, MessageCompensationRecord.STATUS_PROCESSING)
                    .le(UPDATE_TIME, processingDeadline)));
        } else {
            wrapper.eq(STATUS, MessageCompensationRecord.STATUS_PENDING)
                .and(x -> x.isNull(NEXT_RETRY_TIME).or().le(NEXT_RETRY_TIME, now));
        }
        // limit 来自内部 batchSize 配置（上限受控），直接内联 LIMIT，避免依赖分页插件装配
        wrapper.orderByAsc(CREATE_TIME).last("LIMIT " + limit);

        return mapper.selectList(wrapper).stream()
            .map(MybatisMessageCompensationRepository::toRecord)
            .toList();
    }

    // ==================== 运维扩展能力 ====================

    @Override
    public CompensationStats stats() {
        return stats(null);
    }

    @Override
    public CompensationStats statsByService(String serviceName) {
        return stats(serviceName);
    }

    private CompensationStats stats(String serviceName) {
        boolean scoped = serviceName != null && !serviceName.isBlank();
        QueryWrapper<MessageCompensationDO> wrapper = new QueryWrapper<>();
        if (scoped) {
            wrapper.eq(SERVICE_NAME, serviceName);
        }
        wrapper.select(STATUS, "COUNT(*) AS cnt").groupBy(STATUS);

        long pending = 0;
        long processing = 0;
        long success = 0;
        long failed = 0;

        for (Map<String, Object> row : mapper.selectMaps(wrapper)) {
            Number statusValue = (Number) row.get(STATUS);
            Number countValue = (Number) row.get("cnt");
            if (statusValue == null || countValue == null) {
                continue;
            }
            int status = statusValue.intValue();
            long count = countValue.longValue();
            switch (status) {
                case MessageCompensationRecord.STATUS_PENDING -> pending += count;
                case MessageCompensationRecord.STATUS_PROCESSING -> processing += count;
                case MessageCompensationRecord.STATUS_SUCCESS -> success += count;
                case MessageCompensationRecord.STATUS_FAILED -> failed += count;
                default -> { /* 未知状态不计入，避免误报 */ }
            }
        }

        return new CompensationStats(pending, processing, success, failed);
    }

    /**
     * 将失败（需人工介入）的记录重置为待处理，并清零重试次数
     * <p>
     * limit 上限 500，防止动态 IN 拼接过长或参数过多。
     * <p>
     * 注意：next_retry_time 置为当前时间，下一轮扫描会立即重发。
     * 重发前请先确认 MQ 已恢复，否则这些记录会重新进入重试周期。
     */
    @Override
    public int requeueFailed(int limit) {
        return requeueFailed(null, limit);
    }

    @Override
    public int requeueFailed(String serviceName, int limit) {
        // LIMIT 传 0 或负数会直接报错，这里兜底为 1；上限 500 防止大面积重放
        int cappedLimit = Math.max(1, Math.min(limit, 500));
        boolean scoped = serviceName != null && !serviceName.isBlank();

        QueryWrapper<MessageCompensationDO> selectWrapper = new QueryWrapper<MessageCompensationDO>()
            .select(ID)
            .eq(STATUS, MessageCompensationRecord.STATUS_FAILED);
        if (scoped) {
            selectWrapper.eq(SERVICE_NAME, serviceName);
        }
        selectWrapper.orderByAsc(CREATE_TIME).last("LIMIT " + cappedLimit);

        List<Long> ids = mapper.selectList(selectWrapper).stream()
            .map(MessageCompensationDO::getId)
            .toList();
        if (ids.isEmpty()) {
            return 0;
        }

        UpdateWrapper<MessageCompensationDO> updateWrapper = new UpdateWrapper<MessageCompensationDO>()
            .set(STATUS, MessageCompensationRecord.STATUS_PENDING)
            .set(RETRY_COUNT, 0)
            .set(NEXT_RETRY_TIME, LocalDateTime.now())
            .set(UPDATE_TIME, LocalDateTime.now())
            .set(ERROR_MESSAGE, null)
            .in(ID, ids)
            // 再带上 status 条件：SELECT 与 UPDATE 之间可能被并发抢走，避免把已重发的记录洗回待处理
            .eq(STATUS, MessageCompensationRecord.STATUS_FAILED);
        if (scoped) {
            updateWrapper.eq(SERVICE_NAME, serviceName);
        }
        return mapper.update(null, updateWrapper);
    }

    @Override
    public int requeueById(Long id, String serviceName) {
        if (id == null || serviceName == null || serviceName.isBlank()) {
            return 0;
        }
        LocalDateTime now = LocalDateTime.now();
        return mapper.update(null, new UpdateWrapper<MessageCompensationDO>()
            .set(STATUS, MessageCompensationRecord.STATUS_PENDING)
            .set(RETRY_COUNT, 0)
            .set(NEXT_RETRY_TIME, now)
            .set(UPDATE_TIME, now)
            .set(ERROR_MESSAGE, null)
            .eq(ID, id)
            .eq(SERVICE_NAME, serviceName)
            .eq(STATUS, MessageCompensationRecord.STATUS_FAILED));
    }

    @Override
    public List<MessageCompensationRecord> findByStatus(int status, int limit) {
        QueryWrapper<MessageCompensationDO> wrapper = new QueryWrapper<MessageCompensationDO>()
            .eq(STATUS, status)
            .orderByAsc(CREATE_TIME)
            .last("LIMIT " + limit);
        return mapper.selectList(wrapper).stream()
            .map(MybatisMessageCompensationRepository::toRecord)
            .toList();
    }

    @Override
    public Page<MessageCompensationRecord> pageQuery(String serviceName, CompensationQuery query, Page<?> page) {
        long current = Math.max(page.getCurrent(), 1);
        long size = Math.max(page.getSize(), 1);

        QueryWrapper<MessageCompensationDO> wrapper = new QueryWrapper<MessageCompensationDO>()
            .eq(SERVICE_NAME, serviceName);
        if (query != null) {
            if (query.getStatus() != null) {
                wrapper.eq(STATUS, query.getStatus());
            }
            if (hasText(query.getTopic())) {
                wrapper.like(TOPIC, query.getTopic().trim());
            }
            if (hasText(query.getKeyword())) {
                String keyword = query.getKeyword().trim();
                wrapper.and(w -> w.like(MESSAGE_ID, keyword).or().like(MESSAGE_KEY, keyword));
            }
            if (query.getStartTime() != null) {
                wrapper.ge(CREATE_TIME, query.getStartTime());
            }
            if (query.getEndTime() != null) {
                wrapper.le(CREATE_TIME, query.getEndTime());
            }
        }

        Page<MessageCompensationDO> mpPage = new Page<>(current, size);
        mapper.selectPage(mpPage, wrapper.select(LIST_COLUMNS).orderByDesc(CREATE_TIME, ID));

        return new Page<MessageCompensationRecord>(current, size, mpPage.getTotal())
            .setList(mpPage.getRecords().stream()
                .map(MybatisMessageCompensationRepository::toRecord)
                .toList());
    }

    @Override
    public MessageCompensationRecord findById(Long id, String serviceName) {
        if (id == null || serviceName == null || serviceName.isBlank()) {
            return null;
        }
        MessageCompensationDO record = mapper.selectOne(new QueryWrapper<MessageCompensationDO>()
            .eq(ID, id)
            .eq(SERVICE_NAME, serviceName));
        return record == null ? null : toRecord(record);
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    /**
     * 按 messageId 查询
     * <p>
     * messageId 是 UUID，正常只对应一条；若表上没建唯一索引且存在脏数据，固定返回最早插入的那条，
     * 保证多次查询结果一致。
     */
    @Override
    public MessageCompensationRecord findByMessageId(String messageId) {
        // 显式 orderByAsc(ID)：同一 message_id 可能有多条历史记录，必须固定取最早一条，
        // 否则数据库返回顺序变化会让重试逻辑处理到不同记录
        MessageCompensationDO record = mapper.selectOne(new QueryWrapper<MessageCompensationDO>()
            .eq(MESSAGE_ID, messageId)
            .orderByAsc(ID)
            .last("LIMIT 1"), false);
        return record == null ? null : toRecord(record);
    }

    // ==================== 领域模型 ↔ DO ====================

    private static MessageCompensationDO toDO(MessageCompensationRecord record) {
        MessageCompensationDO recordDO = new MessageCompensationDO();
        BeanUtils.copyProperties(record, recordDO);
        return recordDO;
    }

    private static MessageCompensationRecord toRecord(MessageCompensationDO recordDO) {
        MessageCompensationRecord record = new MessageCompensationRecord();
        BeanUtils.copyProperties(recordDO, record);
        return record;
    }
}

package com.youyu.framework.mq.enhancer.dlq;

import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.i18n.I18N;
import com.youyu.framework.datasource.mybatis.Page;
import lombok.extern.slf4j.Slf4j;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 死信运维服务（按服务隔离）。
 * <p>
 * 由 starter 自动装配，服务名取 {@code spring.application.name}：
 * 多服务共用一张死信表时，每个服务的入口只能看到/操作自己的记录。
 * 业务服务只需写一个薄 Controller（鉴权、菜单、路由），查询/重放/删除逻辑都在这里。
 */
@Slf4j
public class DeadLetterAdminService {

    /** 单页最大条数（运维页面只用于排查） */
    private static final long MAX_PAGE_SIZE = 200L;

    private final DeadLetterRepository deadLetterRepository;
    private final DeadLetterReplayService replayService;
    private final String serviceName;

    public DeadLetterAdminService(DeadLetterRepository deadLetterRepository,
                                  DeadLetterReplayService replayService,
                                  String serviceName) {
        this.deadLetterRepository = deadLetterRepository;
        this.replayService = replayService;
        this.serviceName = serviceName;
    }

    public String serviceName() {
        return serviceName;
    }

    /**
     * 分页条件查询（兼容 dev 验证接口，返回原始记录）。
     */
    public DeadLetterRepository.PageResult<DeadLetterRecord> find(
            String topic, Integer status,
            LocalDateTime from, LocalDateTime to,
            int page, int size) {
        DeadLetterQuery query = new DeadLetterQuery();
        query.setTopic(topic);
        query.setStatus(status);
        query.setStartTime(from);
        query.setEndTime(to);
        return deadLetterRepository.findByCondition(serviceName, query, page, size);
    }

    /**
     * 分页查询当前服务的死信（列表不含消息体 / headers / 堆栈）。
     */
    public Page<DeadLetterView> page(DeadLetterQuery query, Page<?> page) {
        // 运维页只用于排查，限制单页上限，避免误传大 pageSize 拖库
        if (page.getSize() > MAX_PAGE_SIZE) {
            page.setSize(MAX_PAGE_SIZE);
        }
        DeadLetterRepository.PageResult<DeadLetterRecord> result =
                deadLetterRepository.findByCondition(serviceName, query,
                        (int) page.getCurrent(), (int) page.getSize());
        return new Page<DeadLetterView>(page.getCurrent(), page.getSize(), result.total())
                .setList(result.records().stream()
                        .map(record -> DeadLetterView.of(record, false))
                        .toList());
    }

    /**
     * 详情（含消息体 / headers / 堆栈）；不存在时抛出参数异常，由全局异常处理转成业务错误。
     */
    public DeadLetterView detail(Long id) {
        if (id == null) {
            throw new IllegalArgumentException(I18N.msg(BaseI18nKey.DEAD_LETTER_ID_REQUIRED));
        }
        DeadLetterRecord record = deadLetterRepository.findById(id, serviceName)
                .orElseThrow(() -> new IllegalArgumentException(
                        I18N.msg(BaseI18nKey.DEAD_LETTER_NOT_FOUND, id)));
        return DeadLetterView.of(record, true);
    }

    /**
     * 重放单条死信（立即重新投递到原 topic）。
     */
    public boolean replay(Long id, String operator) {
        if (id == null) {
            throw new IllegalArgumentException(I18N.msg(BaseI18nKey.DEAD_LETTER_ID_REQUIRED));
        }
        return replayService.replayById(id, operator);
    }

    /**
     * 批量重放当前服务下所有待处理死信。
     *
     * @param limit 本次最多重放多少条（1~500，默认 100）
     */
    public int replayPending(Integer limit, String operator) {
        return replayService.replayPending(limit, operator);
    }

    /**
     * 标记为已忽略，不再重放。
     *
     * @return 影响行数（0 表示记录不存在、不属于当前服务或状态不允许）
     */
    public int markIgnored(Long id) {
        if (id == null) {
            throw new IllegalArgumentException(I18N.msg(BaseI18nKey.DEAD_LETTER_ID_REQUIRED));
        }
        var opt = deadLetterRepository.findById(id, serviceName);
        if (opt.isEmpty()) {
            log.warn("[DLQ] 标记忽略失败，未找到记录: id={}, service={}", id, serviceName);
            return 0;
        }
        DeadLetterRecord record = opt.get();
        int status = record.getStatus();
        if (status != DeadLetterRecord.STATUS_PENDING
                && status != DeadLetterRecord.STATUS_REPLAY_FAILED) {
            log.info("[DLQ] 记录状态不允许忽略，跳过: id={}, status={}", id, status);
            return 0;
        }
        record.markIgnored();
        deadLetterRepository.update(record);
        log.info("[DLQ] 已标记忽略: id={}, service={}", id, serviceName);
        return 1;
    }

    /**
     * 删除当前服务的一条死信。
     *
     * @return 影响行数（0 表示记录不存在或不属于当前服务）
     */
    public int delete(Long id) {
        if (id == null) {
            throw new IllegalArgumentException(I18N.msg(BaseI18nKey.DEAD_LETTER_ID_REQUIRED));
        }
        return deadLetterRepository.deleteById(id, serviceName);
    }

    /**
     * 清理 N 天前的已处理记录（status in 1, 3）
     */
    public int cleanupBeforeDays(int days) {
        LocalDateTime before = LocalDateTime.now().minusDays(days);
        int affected = deadLetterRepository.deleteOlderThan(before,
                List.of(DeadLetterRecord.STATUS_REPLAYED, DeadLetterRecord.STATUS_IGNORED));
        log.info("[DLQ] 清理完成: before={}, 影响行数={}", before, affected);
        return affected;
    }

    /**
     * 统计当前服务各状态数量（兼容 dev 验证接口）。
     */
    public Map<Integer, Long> countByStatus() {
        return deadLetterRepository.countByStatus(serviceName);
    }

    /**
     * 当前服务的四态计数（运维页面顶部卡片）。
     */
    public DeadLetterStats stats() {
        Map<Integer, Long> counts = deadLetterRepository.countByStatus(serviceName);
        return new DeadLetterStats(
                counts.getOrDefault(DeadLetterRecord.STATUS_PENDING, 0L),
                counts.getOrDefault(DeadLetterRecord.STATUS_REPLAYED, 0L),
                counts.getOrDefault(DeadLetterRecord.STATUS_REPLAY_FAILED, 0L),
                counts.getOrDefault(DeadLetterRecord.STATUS_IGNORED, 0L));
    }
}

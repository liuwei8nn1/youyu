package com.youyu.framework.mq.compensation.admin;

import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.exception.GenericErrorCode;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.framework.mq.compensation.domain.model.CompensationStats;
import com.youyu.framework.mq.compensation.domain.model.MessageCompensationRecord;
import com.youyu.framework.mq.compensation.domain.query.CompensationQuery;
import com.youyu.framework.mq.compensation.domain.repository.MessageCompensationAdminRepository;
import com.youyu.common.i18n.AssertParam;

/**
 * MQ 补偿运维服务（按服务隔离）。
 * <p>
 * 由 starter 自动装配，服务名取 {@code spring.application.name}：
 * 多服务共用一张补偿表时，每个服务的 Controller 只能看到/操作自己的记录。
 * 业务服务只需写一个薄 Controller（鉴权、菜单、路由），查询与重置逻辑都在这里。
 */
public class MqCompensationAdminService {

    /** 单次批量重放上限，与仓储实现保持一致 */
    private static final int MAX_REQUEUE_LIMIT = 500;

    /** 单页最大条数（运维页面只用于排查） */
    private static final long MAX_PAGE_SIZE = 200L;

    private final MessageCompensationAdminRepository adminRepository;
    private final String serviceName;

    public MqCompensationAdminService(MessageCompensationAdminRepository adminRepository, String serviceName) {
        this.adminRepository = adminRepository;
        this.serviceName = serviceName;
    }

    public String serviceName() {
        return serviceName;
    }

    public CompensationStats stats() {
        return adminRepository.statsByService(serviceName);
    }

    public Page<CompensationRecordView> page(CompensationQuery query, Page<?> page) {
        // 运维页只用于排查，限制单页上限，避免误传大 pageSize 拖库
        if (page.getSize() > MAX_PAGE_SIZE) {
            page.setSize(MAX_PAGE_SIZE);
        }
        Page<MessageCompensationRecord> records = adminRepository.pageQuery(serviceName, query, page);
        return new Page<CompensationRecordView>(records.getCurrent(), records.getSize(), records.getTotal())
            .setList(records.getRecords().stream().map(CompensationRecordView::of).toList());
    }

    /** 详情（含消息体）；不存在时按业务资源不存在返回（404001，HTTP 200），与死信管理口径一致 */
    public CompensationRecordView detail(Long id) {
        AssertParam.assertNotNull(id, BaseI18nKey.MQ_COMPENSATION_ID_REQUIRED);
        MessageCompensationRecord record = adminRepository.findById(id, serviceName);
        if (record == null) {
            throw BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND,
                    BaseI18nKey.MQ_COMPENSATION_NOT_FOUND, id);
        }
        return CompensationRecordView.of(record);
    }

    /**
     * 单条重放：仅允许把「失败」状态重置为待处理。
     *
     * @return 影响行数（0 表示记录不存在、不属于当前服务或已不是失败状态）
     */
    public int requeue(Long id) {
        AssertParam.assertNotNull(id, BaseI18nKey.MQ_COMPENSATION_ID_REQUIRED);
        return adminRepository.requeueById(id, serviceName);
    }

    /**
     * 批量重放当前服务下所有失败记录。
     *
     * @param limit 本次最多重放多少条（1~500，默认 100）
     */
    public int requeueFailed(Integer limit) {
        int effective = limit == null ? 100 : Math.max(1, Math.min(limit, MAX_REQUEUE_LIMIT));
        return adminRepository.requeueFailed(serviceName, effective);
    }
}

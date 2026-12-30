package com.youyu.ai.application.service;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.ai.application.dto.KnowledgeBaseRequest;
import com.youyu.ai.domain.model.AiKnowledgeBase;
import com.youyu.ai.domain.repository.AiKnowledgeBaseRepository;
import com.youyu.ai.interfaces.vo.KnowledgeBaseVO;
import com.youyu.basics.api.operlog.dto.OperLogMessage;
import com.youyu.basics.sdk.operlog.OperLogParams;
import com.youyu.basics.sdk.operlog.OperLogPublisher;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.exception.GenericErrorCode;
import com.youyu.common.i18n.AssertBusiness;
import com.youyu.framework.context.UserContextHolder;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 管理端知识库应用服务：知识库 CRUD 与简单用户可见性授权。
 * <p>
 * 可见性规则：PUBLIC 所有用户可检索；RESTRICTED 仅 owner 与授权用户可检索。
 * 管理端接口由 {@code ai:knowledge:*} 管理权限控制，知识库内仍有文档时禁止删除，避免产生孤儿资料。
 */
@Slf4j
@Service
public class AiKnowledgeBaseApplicationService {

    @Resource
    private AiKnowledgeBaseRepository baseRepository;

    @Resource
    private TransactionTemplate transactionTemplate;

    @Resource
    private OperLogPublisher operLogPublisher;

    public List<KnowledgeBaseVO> list() {
        List<AiKnowledgeBase> bases = baseRepository.listAll();
        if (bases.isEmpty()) {
            return List.of();
        }
        List<Long> baseIds = bases.stream().map(AiKnowledgeBase::getId).toList();
        Map<Long, Long> docCounts = baseRepository.countDocsByKbIds(baseIds);
        Map<Long, List<Long>> grants = baseRepository.findGrantUserIdsByKbIds(baseIds);
        return bases.stream()
                .map(base -> toVO(base, docCounts.getOrDefault(base.getId(), 0L),
                        grants.getOrDefault(base.getId(), List.of())))
                .toList();
    }

    public Long create(KnowledgeBaseRequest request) {
        String name = request.getName().trim();
        if (baseRepository.existsByName(name, null)) {
            throw BusinessFaultException.of(AiI18nKey.AI_KNOWLEDGE_BASE_NAME_DUPLICATE);
        }
        String visibility = normalizeVisibility(request.getVisibility());
        Long ownerId = UserContextHolder.getUserId();
        Long id;
        try {
            id = transactionTemplate.execute(status -> {
                Long baseId = baseRepository.save(AiKnowledgeBase.create(name, trimToNull(request.getDescription()),
                        visibility, ownerId));
                if (AiKnowledgeBase.VISIBILITY_RESTRICTED.equals(visibility)) {
                    baseRepository.replaceGrants(baseId, request.getUserIds());
                }
                return baseId;
            });
        } catch (DuplicateKeyException e) {
            throw BusinessFaultException.of(AiI18nKey.AI_KNOWLEDGE_BASE_NAME_DUPLICATE);
        }
        publishAudit("创建AI知识库", Map.of("kbId", id, "name", name, "visibility", visibility));
        log.info("AI知识库已创建: kbId={}, name={}, visibility={}", id, name, visibility);
        return id;
    }

    public void update(KnowledgeBaseRequest request) {
        Long id = request.getId();
        AssertBusiness.assertNotNull(id, AiI18nKey.AI_KNOWLEDGE_BASE_ID_REQUIRED);
        AiKnowledgeBase existing = requireBase(id);
        String name = request.getName().trim();
        if (baseRepository.existsByName(name, id)) {
            throw BusinessFaultException.of(AiI18nKey.AI_KNOWLEDGE_BASE_NAME_DUPLICATE);
        }
        String visibility = normalizeVisibility(request.getVisibility());
        try {
            transactionTemplate.executeWithoutResult(status -> {
                int updated = baseRepository.update(AiKnowledgeBase.restore(existing.getId(), name,
                        trimToNull(request.getDescription()), visibility, existing.getOwnerId(),
                        existing.getCreateTime(), existing.getUpdateTime()));
                if (updated <= 0) {
                    throw BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND,
                            AiI18nKey.AI_KNOWLEDGE_BASE_NOT_FOUND);
                }
                if (AiKnowledgeBase.VISIBILITY_RESTRICTED.equals(visibility)) {
                    baseRepository.replaceGrants(id, request.getUserIds());
                } else {
                    // 改为 PUBLIC 后清空旧的定向授权，避免再次切回 RESTRICTED 时残留历史用户。
                    baseRepository.replaceGrants(id, List.of());
                }
            });
        } catch (DuplicateKeyException e) {
            throw BusinessFaultException.of(AiI18nKey.AI_KNOWLEDGE_BASE_NAME_DUPLICATE);
        }
        publishAudit("修改AI知识库", Map.of("kbId", id, "name", name, "visibility", visibility));
        log.info("AI知识库已更新: kbId={}, name={}, visibility={}", id, name, visibility);
    }

    public void delete(Long id) {
        AiKnowledgeBase base = transactionTemplate.execute(status -> {
            // 与资料上传保存共用知识库行锁：防止“上传校验通过 → 删除空库 → 上传落库”产生孤儿资料
            AiKnowledgeBase locked = baseRepository.findByIdForUpdate(id)
                    .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND,
                            AiI18nKey.AI_KNOWLEDGE_BASE_NOT_FOUND));
            if (baseRepository.countDocs(id) > 0) {
                throw BusinessFaultException.of(AiI18nKey.AI_KNOWLEDGE_BASE_HAS_DOCS);
            }
            baseRepository.replaceGrants(id, List.of());
            boolean removed = baseRepository.removeById(id);
            if (!removed) {
                throw BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND,
                        AiI18nKey.AI_KNOWLEDGE_BASE_NOT_FOUND);
            }
            return locked;
        });
        publishAudit("删除AI知识库", Map.of("kbId", id, "name", base.getName()));
        log.info("AI知识库已删除: kbId={}, name={}", id, base.getName());
    }

    private KnowledgeBaseVO toVO(AiKnowledgeBase base, long docCount, List<Long> grantUserIds) {
        KnowledgeBaseVO vo = new KnowledgeBaseVO();
        vo.setId(base.getId());
        vo.setName(base.getName());
        vo.setDescription(base.getDescription());
        vo.setVisibility(base.getVisibility());
        vo.setOwnerId(base.getOwnerId());
        vo.setGrantUserIds(AiKnowledgeBase.VISIBILITY_RESTRICTED.equals(base.getVisibility())
                ? new ArrayList<>(grantUserIds) : new ArrayList<>());
        vo.setDocCount(docCount);
        vo.setCreateTime(base.getCreateTime());
        vo.setUpdateTime(base.getUpdateTime());
        return vo;
    }

    private AiKnowledgeBase requireBase(Long id) {
        return baseRepository.findById(id)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND,
                        AiI18nKey.AI_KNOWLEDGE_BASE_NOT_FOUND));
    }

    private static String normalizeVisibility(String visibility) {
        return StringUtils.hasText(visibility) ? visibility.trim() : AiKnowledgeBase.VISIBILITY_PUBLIC;
    }

    private static String trimToNull(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        return value.trim();
    }

    private void publishAudit(String operation, Object params) {
        operLogPublisher.publish(OperLogMessage.builder()
                .module("ai")
                .operation(operation)
                .params(OperLogParams.of(params))
                .build());
    }
}
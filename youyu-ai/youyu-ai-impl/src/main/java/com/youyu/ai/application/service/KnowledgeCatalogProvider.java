package com.youyu.ai.application.service;

import com.youyu.ai.domain.model.AiKnowledgeBase;
import com.youyu.ai.domain.model.AiKnowledgeDoc;
import com.youyu.ai.domain.model.KnowledgeCatalog;
import com.youyu.ai.domain.model.KnowledgeDocTitle;
import com.youyu.ai.domain.model.KnowledgeSearchScope;
import com.youyu.ai.domain.repository.AiKnowledgeBaseRepository;
import com.youyu.ai.domain.repository.AiKnowledgeDocRepository;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 按本轮检索范围构建「可检索知识库清单」。
 * <p>
 * 范围来自调用方已解析好的 {@link KnowledgeSearchScope}：普通聊天是按登录用户 ACL 过滤后的
 * {@code ofAccessible(...)}（只含 PUBLIC、自己是 owner、被授权的 RESTRICTED 库，无权库不会出现在清单里）；
 * 评测 / 调试是显式范围（单文档 / 指定库 / 全部）。
 * <p>
 * 展示条目最多 {@value KnowledgeCatalog#MAX_ENTRIES} 个、只为这前几个库查资料标题；
 * 但返回的 {@code kbIds} 始终是完整检索范围（不截断），轮次快照与实际检索范围保持一致。
 * 单文档范围只展示该文档自己的标题，不把同库其他资料带进规划提示，保持评测隔离。
 */
@Service
public class KnowledgeCatalogProvider {

    @Resource
    private AiKnowledgeBaseRepository knowledgeBaseRepository;

    @Resource
    private AiKnowledgeDocRepository knowledgeDocRepository;

    /** 按检索范围解析知识库清单；无可用库返回 {@link KnowledgeCatalog#EMPTY} */
    public KnowledgeCatalog forScope(KnowledgeSearchScope scope) {
        if (scope == null) {
            return KnowledgeCatalog.EMPTY;
        }
        if (scope.kbId() == null && scope.docId() != null) {
            return docScopeCatalog(scope.docId());
        }
        if (scope.kbId() != null) {
            return catalogByKnownIds(List.of(scope.kbId()));
        }
        if (scope.allowedKbIds() != null) {
            if (scope.allowedKbIds().isEmpty()) {
                return KnowledgeCatalog.EMPTY;
            }
            return catalogByKnownIds(scope.allowedKbIds());
        }
        // 全量范围：只取全部 ID，再按展示上限查询知识库元信息
        List<Long> allIds = knowledgeBaseRepository.listAllIds();
        if (allIds == null || allIds.isEmpty()) {
            return KnowledgeCatalog.EMPTY;
        }
        return buildCatalog(allIds, knowledgeBaseRepository.findSummariesByIds(
                allIds.stream().filter(Objects::nonNull).limit(KnowledgeCatalog.MAX_ENTRIES).toList()));
    }

    /** 已知检索库 ID：只查进入清单展示的前 {@value KnowledgeCatalog#MAX_ENTRIES} 个库的元信息 */
    private KnowledgeCatalog catalogByKnownIds(List<Long> kbIds) {
        if (kbIds == null || kbIds.isEmpty()) {
            return KnowledgeCatalog.EMPTY;
        }
        List<Long> resolved = new ArrayList<>(new LinkedHashSet<>(
                kbIds.stream().filter(Objects::nonNull).toList()));
        if (resolved.isEmpty()) {
            return KnowledgeCatalog.EMPTY;
        }
        List<Long> displayCandidates = resolved.stream()
                .limit(KnowledgeCatalog.MAX_ENTRIES)
                .toList();
        return buildCatalog(resolved, knowledgeBaseRepository.findSummariesByIds(displayCandidates));
    }

    /** 单文档范围：知识库取资料所属库，资料标题只放这一篇（READY 才放），不泄漏同库其他文档 */
    private KnowledgeCatalog docScopeCatalog(Long docId) {
        AiKnowledgeDoc doc = knowledgeDocRepository.findById(docId).orElse(null);
        if (doc == null || doc.getKbId() == null) {
            return KnowledgeCatalog.EMPTY;
        }
        List<Long> kbIds = List.of(doc.getKbId());
        AiKnowledgeBase base = knowledgeBaseRepository.findById(doc.getKbId()).orElse(null);
        if (base == null) {
            return new KnowledgeCatalog(List.of(), kbIds);
        }
        List<String> titles = doc.isSearchable() && StringUtils.hasText(doc.getTitle())
                ? List.of(doc.getTitle().trim())
                : List.of();
        KnowledgeCatalog.Entry entry = new KnowledgeCatalog.Entry(base.getId(), base.getName(),
                base.getDescription(), titles);
        return new KnowledgeCatalog(List.of(entry), kbIds);
    }

    /** 按完整检索范围构建清单：展示条目截断到上限，资料标题只为进入提示的库查询 */
    private KnowledgeCatalog buildCatalog(List<Long> kbIds, List<AiKnowledgeBase> bases) {
        if (kbIds == null || kbIds.isEmpty()) {
            return KnowledgeCatalog.EMPTY;
        }
        List<Long> resolved = new ArrayList<>(new LinkedHashSet<>(
                kbIds.stream().filter(Objects::nonNull).toList()));
        if (resolved.isEmpty()) {
            return KnowledgeCatalog.EMPTY;
        }
        if (bases == null || bases.isEmpty()) {
            return new KnowledgeCatalog(List.of(), resolved);
        }
        Map<Long, AiKnowledgeBase> baseById = new LinkedHashMap<>();
        for (AiKnowledgeBase base : bases) {
            if (base != null && base.getId() != null) {
                baseById.putIfAbsent(base.getId(), base);
            }
        }
        List<Long> displayKbIds = new ArrayList<>();
        for (Long kbId : resolved) {
            if (baseById.containsKey(kbId)) {
                displayKbIds.add(kbId);
                if (displayKbIds.size() >= KnowledgeCatalog.MAX_ENTRIES) {
                    break;
                }
            }
        }
        if (displayKbIds.isEmpty()) {
            return new KnowledgeCatalog(List.of(), resolved);
        }
        Map<Long, List<String>> titlesByKb = readyDocTitles(displayKbIds);
        List<KnowledgeCatalog.Entry> entries = new ArrayList<>(displayKbIds.size());
        for (Long kbId : displayKbIds) {
            AiKnowledgeBase base = baseById.get(kbId);
            entries.add(new KnowledgeCatalog.Entry(base.getId(), base.getName(), base.getDescription(),
                    titlesByKb.getOrDefault(kbId, List.of())));
        }
        return new KnowledgeCatalog(entries, resolved);
    }

    /** 各库 READY 资料标题（SQL 层已按库限量，这里只做去重与截断） */
    private Map<Long, List<String>> readyDocTitles(List<Long> kbIds) {
        List<KnowledgeDocTitle> docs = knowledgeDocRepository.findReadyTitlesByKbIds(kbIds,
                KnowledgeCatalog.MAX_DOC_TITLES);
        if (docs == null || docs.isEmpty()) {
            return Map.of();
        }
        Map<Long, LinkedHashSet<String>> titles = new LinkedHashMap<>();
        for (KnowledgeDocTitle doc : docs) {
            if (doc == null || doc.kbId() == null || !StringUtils.hasText(doc.title())) {
                continue;
            }
            if (!kbIds.contains(doc.kbId())) {
                continue;
            }
            LinkedHashSet<String> kbTitles = titles.computeIfAbsent(doc.kbId(), key -> new LinkedHashSet<>());
            if (kbTitles.size() < KnowledgeCatalog.MAX_DOC_TITLES) {
                kbTitles.add(doc.title().trim());
            }
        }
        Map<Long, List<String>> result = new LinkedHashMap<>();
        for (Map.Entry<Long, LinkedHashSet<String>> entry : titles.entrySet()) {
            result.put(entry.getKey(), new ArrayList<>(entry.getValue()));
        }
        return result;
    }
}

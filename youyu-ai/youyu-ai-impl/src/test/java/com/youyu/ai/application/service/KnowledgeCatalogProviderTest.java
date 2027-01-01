package com.youyu.ai.application.service;

import com.youyu.ai.domain.model.*;
import com.youyu.ai.domain.repository.AiKnowledgeBaseRepository;
import com.youyu.ai.domain.repository.AiKnowledgeDocRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 可检索知识库清单：范围解析（单库 / 单文档 / ACL 列表 / 全量）+ 只收 READY 资料标题（轻量投影）。
 */
class KnowledgeCatalogProviderTest {

    @Test
    @DisplayName("按 ACL 列表构建清单：只查可访问库元信息与 READY 标题，标题投影去重")
    void buildsCatalogForAccessibleKbIdsOnly() {
        AiKnowledgeBaseRepository bases = mock(AiKnowledgeBaseRepository.class);
        AiKnowledgeDocRepository docs = mock(AiKnowledgeDocRepository.class);
        KnowledgeCatalogProvider provider = provider(bases, docs);

        LocalDateTime now = LocalDateTime.of(2026, 12, 29, 10, 0);
        AiKnowledgeBase publicBase = AiKnowledgeBase.restore(10L, "平台政策库", "发货与退换规则", "PUBLIC", 1L,
                now, now);
        when(bases.findSummariesByIds(List.of(10L))).thenReturn(List.of(publicBase));
        List<KnowledgeDocTitle> summaries = List.of(
                new KnowledgeDocTitle(10L, "退换货规则"),
                new KnowledgeDocTitle(10L, "退换货规则"),
                new KnowledgeDocTitle(11L, "内部话术"));
        when(docs.findReadyTitlesByKbIds(anyList(), anyInt())).thenReturn(summaries);

        KnowledgeCatalog catalog = provider.forScope(KnowledgeSearchScope.ofAccessible(List.of(10L)));

        assertEquals(List.of(10L), catalog.kbIds());
        assertEquals(1, catalog.entries().size());
        KnowledgeCatalog.Entry entry = catalog.entries().get(0);
        assertEquals("平台政策库", entry.name());
        assertEquals("发货与退换规则", entry.description());
        assertEquals(List.of("退换货规则"), entry.docTitles());
        verify(bases, never()).listAll();
    }

    @Test
    @DisplayName("ACL 列表为空：没有任何可访问知识库，不查知识库元信息与资料标题")
    void emptyAccessibleListReturnsEmptyCatalog() {
        AiKnowledgeBaseRepository bases = mock(AiKnowledgeBaseRepository.class);
        AiKnowledgeDocRepository docs = mock(AiKnowledgeDocRepository.class);
        KnowledgeCatalogProvider provider = provider(bases, docs);

        KnowledgeCatalog catalog = provider.forScope(KnowledgeSearchScope.ofAccessible(List.of()));

        assertTrue(catalog.isEmpty());
        verify(bases, never()).listAll();
        verify(bases, never()).findSummariesByIds(anyList());
        verify(bases, never()).listAllIds();
        verify(docs, never()).findReadyTitlesByKbIds(anyList(), anyInt());
    }

    @Test
    @DisplayName("单文档范围：只查所属库；全量范围先取全部 ID 再按展示上限查元信息")
    void docScopeAndAllScopeResolveKbIds() {
        AiKnowledgeBaseRepository bases = mock(AiKnowledgeBaseRepository.class);
        AiKnowledgeDocRepository docs = mock(AiKnowledgeDocRepository.class);
        KnowledgeCatalogProvider provider = provider(bases, docs);
        LocalDateTime now = LocalDateTime.of(2026, 12, 29, 10, 0);
        AiKnowledgeBase base = AiKnowledgeBase.restore(10L, "平台政策库", null, "PUBLIC", 1L, now, now);
        when(bases.findById(10L)).thenReturn(Optional.of(base));
        when(bases.listAllIds()).thenReturn(List.of(10L));
        when(bases.findSummariesByIds(List.of(10L))).thenReturn(List.of(base));
        AiKnowledgeDoc doc = doc(10L, "退换货规则", true);
        when(docs.findById(5L)).thenReturn(Optional.of(doc));
        when(docs.findReadyTitlesByKbIds(anyList(), anyInt()))
                .thenReturn(List.of(new KnowledgeDocTitle(10L, "退换货规则")));

        KnowledgeCatalog byDoc = provider.forScope(KnowledgeSearchScope.ofDoc(5L));
        assertEquals(List.of(10L), byDoc.kbIds());
        verify(bases, never()).listAll();

        KnowledgeCatalog all = provider.forScope(KnowledgeSearchScope.all());
        assertEquals(List.of(10L), all.kbIds());
        verify(bases, never()).listAll();
    }

    @Test
    @DisplayName("检索范围超过展示上限：entries 截断到 8 个，kbIds 仍是完整检索范围（快照不丢库）")
    void fullScopeKbIdsAreNotTruncatedByDisplayLimit() {
        AiKnowledgeBaseRepository bases = mock(AiKnowledgeBaseRepository.class);
        AiKnowledgeDocRepository docs = mock(AiKnowledgeDocRepository.class);
        KnowledgeCatalogProvider provider = provider(bases, docs);
        LocalDateTime now = LocalDateTime.of(2026, 12, 29, 10, 0);
        List<AiKnowledgeBase> allBases = new java.util.ArrayList<>();
        List<KnowledgeDocTitle> summaries = new java.util.ArrayList<>();
        for (long id = 1; id <= 9; id++) {
            allBases.add(AiKnowledgeBase.restore(id, "库" + id, "说明" + id, "PUBLIC", 1L, now, now));
            summaries.add(new KnowledgeDocTitle(id, "资料" + id));
        }
        when(bases.findSummariesByIds(anyList())).thenReturn(allBases);
        when(docs.findReadyTitlesByKbIds(anyList(), anyInt())).thenReturn(summaries);

        KnowledgeCatalog catalog = provider.forScope(KnowledgeSearchScope.ofAccessible(
                java.util.stream.LongStream.rangeClosed(1, 9).boxed().toList()));

        assertEquals(8, catalog.entries().size(), "进入提示的展示条目最多 8 个");
        assertEquals(java.util.stream.LongStream.rangeClosed(1, 9).boxed().toList(), catalog.kbIds(),
                "kbIds 必须是完整检索范围 1~9，不能被展示上限截断");
        // 只查进入展示的前 8 个库元信息与标题，不加载全部库
        List<Long> firstEight = java.util.stream.LongStream.rangeClosed(1, 8).boxed().toList();
        verify(bases).findSummariesByIds(firstEight);
        verify(bases, never()).listAll();
        verify(docs).findReadyTitlesByKbIds(firstEight, KnowledgeCatalog.MAX_DOC_TITLES);
    }

    @Test
    @DisplayName("单文档范围：资料标题只含该文档自己，不查同库其他资料标题（评测隔离）")
    void docScopeOnlyShowsThatDocTitle() {
        AiKnowledgeBaseRepository bases = mock(AiKnowledgeBaseRepository.class);
        AiKnowledgeDocRepository docs = mock(AiKnowledgeDocRepository.class);
        KnowledgeCatalogProvider provider = provider(bases, docs);
        LocalDateTime now = LocalDateTime.of(2026, 12, 29, 10, 0);
        AiKnowledgeBase base = AiKnowledgeBase.restore(10L, "平台政策库", "说明", "PUBLIC", 1L, now, now);
        when(bases.findById(10L)).thenReturn(Optional.of(base));
        AiKnowledgeDoc targetDoc = doc(10L, "指定文档A", true);
        when(docs.findById(5L)).thenReturn(Optional.of(targetDoc));

        KnowledgeCatalog catalog = provider.forScope(KnowledgeSearchScope.ofDoc(5L));

        assertEquals(List.of(10L), catalog.kbIds());
        assertEquals(1, catalog.entries().size());
        assertEquals(List.of("指定文档A"), catalog.entries().get(0).docTitles());
        verify(docs, never()).findReadyTitlesByKbIds(anyList(), anyInt());

        // 非 READY 的单文档：仍展示所属库，但不带任何标题
        AiKnowledgeDoc notReadyDoc = doc(10L, "未就绪文档", false);
        when(docs.findById(6L)).thenReturn(Optional.of(notReadyDoc));
        KnowledgeCatalog notReady = provider.forScope(KnowledgeSearchScope.ofDoc(6L));
        assertEquals(List.of(10L), notReady.kbIds());
        assertTrue(notReady.entries().get(0).docTitles().isEmpty());
    }

    private KnowledgeCatalogProvider provider(AiKnowledgeBaseRepository bases, AiKnowledgeDocRepository docs) {
        KnowledgeCatalogProvider provider = new KnowledgeCatalogProvider();
        ReflectionTestUtils.setField(provider, "knowledgeBaseRepository", bases);
        ReflectionTestUtils.setField(provider, "knowledgeDocRepository", docs);
        return provider;
    }

    private AiKnowledgeDoc doc(Long kbId, String title, boolean ready) {
        AiKnowledgeDoc doc = mock(AiKnowledgeDoc.class);
        when(doc.getKbId()).thenReturn(kbId);
        when(doc.getTitle()).thenReturn(title);
        when(doc.isSearchable()).thenReturn(ready);
        return doc;
    }
}

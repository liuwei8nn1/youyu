package com.youyu.ai.domain.service.knowledge;

import com.youyu.ai.application.service.KnowledgeRetriever;
import com.youyu.ai.domain.model.KnowledgeChunkHit;
import com.youyu.ai.domain.model.KnowledgeChunkParams;
import com.youyu.ai.domain.model.KnowledgeErrorCode;
import com.youyu.ai.domain.model.KnowledgeLexicalStrategy;
import com.youyu.ai.domain.model.KnowledgeProcessException;
import com.youyu.ai.domain.service.normalize.DocumentNormalizerRegistry;
import com.youyu.ai.domain.service.normalize.MarkdownDocumentNormalizer;
import com.youyu.ai.domain.service.normalize.NormalizedDocument;
import com.youyu.ai.domain.service.normalize.TxtDocumentNormalizer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 知识库阶段一纯逻辑验证：tsquery 拼接 / TXT & MD 归一化 / 切块 / RRF 融合。
 */
class KnowledgePipelineTest {

    @Test
    @DisplayName("tsquery 拼接：OR 保召回；单字符加前缀匹配；过滤纯标点与语法字符")
    void tsQueryBuilder() {
        assertEquals("退:*", TsQueryBuilder.orQuery(List.of("退")));
        assertEquals("生鲜 | 退货", TsQueryBuilder.orQuery(List.of("生鲜", "退货")));
        assertEquals("生鲜 | 退货", TsQueryBuilder.orQuery(List.of("生鲜", "，", "退货")));
        assertEquals("", TsQueryBuilder.orQuery(List.of()));
        assertEquals("", TsQueryBuilder.orQuery(List.of("，", "“”")));
    }

    @Test
    @DisplayName("TXT 归一化：GBK 回退解码、识别章节标题、去页码；二进制内容判失败")
    void txtNormalize() {
        String source = "第一章 总则\r\n\r\n生鲜商品签收后七天内可以申请无理由退货，请保持商品完好。\r\n\r\n第 3 页";
        byte[] gbk = source.getBytes(Charset.forName("GBK"));
        NormalizedDocument doc = new TxtDocumentNormalizer().normalize(gbk, "退货政策");
        assertTrue(doc.markdown().contains("## 第一章 总则"));
        assertTrue(doc.markdown().contains("生鲜商品签收后七天内"));
        assertFalse(doc.markdown().contains("第 3 页"));
        assertTrue(doc.charCount() > 20);

        byte[] binary = new byte[]{0x00, 0x01, 0x02, 0x03};
        KnowledgeProcessException ex = assertThrows(KnowledgeProcessException.class,
                () -> new TxtDocumentNormalizer().normalize(binary, "bad"));
        assertEquals(KnowledgeErrorCode.PARSE_FAILED, ex.getErrorCode());
    }

    @Test
    @DisplayName("MD 归一化：清洗图片/链接/HTML、setext 转 ATX、标题封顶三级、围栏代码块原样")
    void markdownNormalize() {
        String source = """
                # 退货政策

                大标题
                ====

                副标题
                ----

                规则 ![图](a.png) 见 [售后说明](https://example.com)，<b>保留文字</b>

                ```md
                # 代码里的井号不是标题
                <div>
                ```

                #### 四级标题压到三级
                """;
        NormalizedDocument doc = new MarkdownDocumentNormalizer().normalize(
                source.getBytes(StandardCharsets.UTF_8), "退货政策");
        String md = doc.markdown();
        assertTrue(md.contains("# 退货政策"));
        assertTrue(md.contains("# 大标题"));
        assertTrue(md.contains("## 副标题"));
        assertTrue(md.contains("售后说明"));
        assertFalse(md.contains("a.png"));
        assertFalse(md.contains("<b>"));
        assertTrue(md.contains("保留文字"));
        assertTrue(md.contains("```md\n# 代码里的井号不是标题\n<div>\n```"));
        assertTrue(md.contains("### 四级标题压到三级"));
        assertFalse(md.contains("#### 四级标题"));
    }

    @Test
    @DisplayName("归一化：不可见字符 / 全角空格清理、全角结构字符归一；中文标点保留；围栏内原样")
    void normalizePunctuationAndInvisibleChars() {
        String txt = "＃\u3000退货政策\u200B\r\n\r\n全角数字：１２３，中文逗号保留。\u3000第二段";
        NormalizedDocument doc = new TxtDocumentNormalizer().normalize(txt.getBytes(StandardCharsets.UTF_8), "t");
        assertTrue(doc.markdown().startsWith("# 退货政策"));
        assertTrue(doc.markdown().contains("全角数字：123，中文逗号保留。 第二段"));
        assertFalse(doc.markdown().contains("\u200B"));

        String md = "```md\n＃ 保留\u200B原样\n\n代码段第二段\n```\n\n＃ 全角标题";
        NormalizedDocument mdDoc = new MarkdownDocumentNormalizer().normalize(md.getBytes(StandardCharsets.UTF_8), "m");
        assertTrue(mdDoc.markdown().contains("```md\n＃ 保留\u200B原样\n\n代码段第二段\n```"));
        assertTrue(mdDoc.markdown().contains("# 全角标题"));
    }

    @Test
    @DisplayName("切块：TXT 自定义分隔符强制切块边界，切片不跨分隔符")
    void chunkWithSeparator() {
        String text = "第一段内容，讲退货规则。\n====\n第二段内容，讲运费规则。";
        List<MarkdownChunker.ChunkDraft> chunks = MarkdownChunker.chunk(text,
                new MarkdownChunker.ChunkConfig(400, 500, 0, 50), "====");
        assertEquals(2, chunks.size());
        assertTrue(chunks.get(0).content().contains("第一段内容"));
        assertFalse(chunks.get(0).content().contains("第二段内容"));
        assertTrue(chunks.get(1).content().contains("第二段内容"));
    }

    @Test
    @DisplayName("切块参数策略：默认值、maxTokens 换算、显式 maxChars 推导目标长度、关系校验与文档级指纹")
    void chunkPolicy() {
        KnowledgeChunkParams defaults = KnowledgeChunkPolicy.resolve(null, null, null, null, null);
        assertEquals(new KnowledgeChunkParams(400, 500, 60, 50), defaults);
        assertTrue(KnowledgeChunkPolicy.isValid(defaults));

        KnowledgeChunkParams fromTokens = KnowledgeChunkPolicy.resolve(null, null, null, null, 100);
        assertEquals(200, fromTokens.maxChars());
        assertEquals(160, fromTokens.targetChars());
        MarkdownChunker.ChunkConfig cfg = KnowledgeChunkPolicy.toChunkConfig(fromTokens);
        assertEquals(200, cfg.maxChars());
        assertEquals(160, cfg.targetChars());

        KnowledgeChunkParams tokensUpper = KnowledgeChunkPolicy.resolve(null, null, null, null, 2000);
        assertEquals(4000, tokensUpper.maxChars());
        assertEquals(2000, tokensUpper.targetChars(), "目标长度需夹到上限 2000");
        assertTrue(KnowledgeChunkPolicy.isValid(tokensUpper));

        KnowledgeChunkParams onlyMaxUpper = KnowledgeChunkPolicy.resolve(null, 2501, null, null, null);
        assertEquals(2000, onlyMaxUpper.targetChars(), "按 80% 推导后仍需夹到上限 2000");
        assertTrue(KnowledgeChunkPolicy.isValid(onlyMaxUpper));

        KnowledgeChunkParams fromMax = KnowledgeChunkPolicy.resolve(null, 1000, 0, 30, null);
        assertEquals(800, fromMax.targetChars());
        assertEquals(1000, fromMax.maxChars());
        assertEquals(0, fromMax.overlapChars());
        assertTrue(KnowledgeChunkPolicy.isValid(fromMax));
        assertFalse(KnowledgeChunkPolicy.isValid(new KnowledgeChunkParams(600, 500, 0, 30)),
                "目标大于上限应判非法");
        assertFalse(KnowledgeChunkPolicy.isValid(new KnowledgeChunkParams(200, 500, 200, 30)),
                "重叠需小于目标");

        String base = KnowledgeChunkPolicy.fingerprint(defaults, null);
        assertNotEquals(base, KnowledgeChunkPolicy.fingerprint(defaults, "===="));
        assertNotEquals(base, KnowledgeChunkPolicy.fingerprint(fromMax, null));
        assertEquals(base, KnowledgeChunkPolicy.fingerprint(KnowledgeChunkPolicy.resolve(null, null, null, null,
                null), null), "同一有效参数指纹稳定");
    }

    @Test
    @DisplayName("切块：按标题分节带 sectionPath；围栏内 # 不当标题；超长按上限拆并带句首重叠")
    void chunkSectionsAndLimits() {
        String longParagraph = "签收后七天内可以申请无理由退货，请保持商品完好。".repeat(60);
        String markdown = "# 售后政策\n\n## 退货规则\n\n" + longParagraph
                + "\n\n```sh\n# not heading\necho ok\n```\n\n## 运费说明\n\n运费由买家承担。";
        List<MarkdownChunker.ChunkDraft> chunks = MarkdownChunker.chunk(markdown,
                new MarkdownChunker.ChunkConfig(150, 200, 30, 40));
        assertTrue(chunks.size() > 2);
        assertTrue(chunks.stream().allMatch(c -> "售后政策 > 退货规则".equals(c.sectionPath())
                || "售后政策 > 运费说明".equals(c.sectionPath())));
        assertEquals("售后政策 > 退货规则", chunks.get(0).sectionPath());
        assertEquals("售后政策 > 运费说明", chunks.get(chunks.size() - 1).sectionPath());
        // 首片不超过 max-chars；带重叠的后续片不超过 max + overlap
        assertTrue(chunks.get(0).content().length() <= 200);
        for (int i = 1; i < chunks.size(); i++) {
            assertTrue(chunks.get(i).content().length() <= 230, "chunk too long: " + i);
        }
        // 代码围栏保持完整一行（没有被 # 拆成新节）
        assertTrue(chunks.stream().anyMatch(c -> c.content().contains("# not heading")));
    }

    @Test
    @DisplayName("切块：超长 Markdown 表格按行拆，每片重复表头两行")
    void chunkLargeTableRepeatsHeader() {
        StringBuilder table = new StringBuilder("| 商品 | 规则 |\n| --- | --- |\n");
        for (int i = 0; i < 30; i++) {
            table.append("| 商品").append(i).append(" | 签收后七天内可申请无理由退货并保持完好 |\n");
        }
        List<MarkdownChunker.ChunkDraft> chunks = MarkdownChunker.chunk("# 政策\n\n" + table,
                new MarkdownChunker.ChunkConfig(200, 240, 0, 40));
        assertTrue(chunks.size() > 1);
        for (MarkdownChunker.ChunkDraft chunk : chunks) {
            assertTrue(chunk.content().startsWith("| 商品 | 规则 |\n| --- | --- |"), "missing table header");
            assertTrue(chunk.content().length() <= 240);
        }
    }

    @Test
    @DisplayName("切块：超长 Markdown 表格里单行硬切后，每一片（含后续行）都保留表头且不超上限")
    void chunkOversizedTableRowKeepsHeaderForFollowingRows() {
        String longRow = "| 超长行 | " + "签收后七天内可申请无理由退货并保持商品完好。".repeat(12) + " |";
        String normalRow = "| 普通行 | 运费由买家承担 |";
        String table = "| 商品 | 规则 |\n| --- | --- |\n" + longRow + "\n" + normalRow;
        List<MarkdownChunker.ChunkDraft> chunks = MarkdownChunker.chunk("# 政策\n\n" + table,
                new MarkdownChunker.ChunkConfig(200, 240, 0, 40));
        assertTrue(chunks.size() >= 2, "expected oversized table row split + normal row chunk");
        for (MarkdownChunker.ChunkDraft chunk : chunks) {
            assertTrue(chunk.content().startsWith("| 商品 | 规则 |\n| --- | --- |"), "missing table header");
            assertTrue(chunk.content().length() <= 240, "chunk too long: " + chunk.content().length());
        }
        assertTrue(chunks.stream().anyMatch(c -> c.content().contains("普通行")));
    }

    @Test
    @DisplayName("切块：末片过短先与上一片合并且不加重叠，避免重叠段在合并后的正文中间重复")
    void chunkShortTailMergedBeforeOverlap() {
        String first = "签收后七天内可以申请无理由退货，请保持商品完好。".repeat(8);
        String tail = "结尾补充。";
        String markdown = "# 售后政策\n\n" + first + "\n\n" + tail;
        List<MarkdownChunker.ChunkDraft> chunks = MarkdownChunker.chunk(markdown,
                new MarkdownChunker.ChunkConfig(150, 200, 30, 50));
        assertEquals(1, chunks.size());
        assertEquals(first + "\n" + tail, chunks.get(0).content());
    }

    @Test
    @DisplayName("归一化注册表：仅注册 txt / md，未知扩展名判 PARSE_FAILED")
    void normalizerRegistry() {
        DocumentNormalizerRegistry registry = new DocumentNormalizerRegistry(
                List.of(new TxtDocumentNormalizer(), new MarkdownDocumentNormalizer()));
        assertTrue(registry.supports("TXT"));
        assertTrue(registry.supports("md"));
        assertFalse(registry.supports("pdf"));
        KnowledgeProcessException ex = assertThrows(KnowledgeProcessException.class,
                () -> registry.normalize("pdf", new byte[]{1}, "t"));
        assertEquals(KnowledgeErrorCode.PARSE_FAILED, ex.getErrorCode());
    }

    @Test
    @DisplayName("词项策略：大小写不敏感解析，非法值返回 null；默认配置为 BM25")
    void lexicalStrategy() {
        assertEquals(KnowledgeLexicalStrategy.BM25, KnowledgeLexicalStrategy.of(" bm25 "));
        assertEquals(KnowledgeLexicalStrategy.TS_RANK, KnowledgeLexicalStrategy.of("ts_rank"));
        assertNull(KnowledgeLexicalStrategy.of(""));
        assertNull(KnowledgeLexicalStrategy.of("unknown"));
        assertEquals(KnowledgeLexicalStrategy.BM25, KnowledgeRetriever.DEFAULT_LEXICAL_STRATEGY);
    }

    @Test
    @DisplayName("RRF 融合：两路都命中的切片分数更高；单路命中保留；同分按向量排名再词项排名")
    void rrfFusion() {
        KnowledgeRetriever retriever = new KnowledgeRetriever();

        KnowledgeChunkHit l1 = hit(1L, 10L, 0, "文档A");
        KnowledgeChunkHit l2 = hit(2L, 10L, 1, "文档A");
        KnowledgeChunkHit v1 = hit(2L, 10L, 1, "文档A");
        KnowledgeChunkHit v2 = hit(1L, 10L, 0, "文档A");
        KnowledgeChunkHit v3 = hit(3L, 11L, 0, "文档B");

        List<KnowledgeRetriever.FusedHit> fused = retriever.fuse(List.of(l1, l2),
                List.of(v1, v2, v3), 8);
        assertEquals(3, fused.size());
        // chunk 2: lexical rank2 + vector rank1；chunk 1: lexical rank1 + vector rank2 → 同分，
        // tie-break 向量排名升序 → chunk 2 在前
        assertEquals(2L, fused.get(0).chunkId());
        assertEquals(1, fused.get(0).vectorRank());
        assertEquals(2, fused.get(0).lexicalRank());
        assertEquals(1L, fused.get(1).chunkId());
        // 单路命中也参与融合
        assertEquals(3L, fused.get(2).chunkId());
        assertEquals(3, fused.get(2).vectorRank());
        assertNull(fused.get(2).lexicalRank());

        // 融合 TopK 截断
        assertEquals(1, retriever.fuse(List.of(l1), List.of(v1), 1).size());
    }

    private static KnowledgeChunkHit hit(long chunkId, long docId, int chunkIndex, String title) {
        KnowledgeChunkHit hit = new KnowledgeChunkHit();
        hit.setChunkId(chunkId);
        hit.setDocId(docId);
        hit.setChunkIndex(chunkIndex);
        hit.setTitle(title);
        hit.setSectionPath("章节");
        hit.setContent("内容" + chunkId);
        hit.setScore(1.0);
        return hit;
    }
}
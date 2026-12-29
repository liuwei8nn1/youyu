package com.youyu.ai.domain.evaluation;

import com.youyu.ai.domain.evaluation.KnowledgeEvaluationScorer.Chunk;
import com.youyu.ai.domain.evaluation.KnowledgeEvaluationSuite.Case;
import com.youyu.ai.domain.evaluation.KnowledgeEvaluationSuite.Evidence;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 纯评分与用例校验单测：不启动 Spring、不访问数据库、不调用模型。
 */
class KnowledgeEvaluationScorerTest {
    private static final Chunk RETURN = new Chunk(1L, 2L, 4, "退货", "签收次日起七日内");
    private static final Chunk FREIGHT = new Chunk(2L, 2L, 7, "运费", "消费者承担运费");
    private static final List<Evidence> EVIDENCE = List.of(new Evidence(List.of("退货"), List.of("次日")),
            new Evidence(List.of("运费"), List.of("消费者承担")));

    private Case item(List<Evidence> evidence) {
        return new Case("test", "POLICY", "怎么退货", List.of(), List.of("POLICY"), true,
                evidence.isEmpty() ? "REFUSE" : "ANSWER", evidence, List.of("七日|7天"), List.of("永久免费"));
    }

    @Test
    void partialEvidenceAndContextTrimmingRemainVisible() {
        var score = KnowledgeEvaluationScorer.retrieval(item(EVIDENCE), List.of(RETURN, FREIGHT), List.of(RETURN));
        assertEquals(1.0, score.recallAt8());
        assertEquals(0.5, score.selectedEvidenceRecall());
        assertFalse(score.allEvidenceSelected());
        assertTrue(score.top1());
    }

    @Test
    void ranksAndTop8UseEvidenceRatherThanDatabaseIds() {
        var irrelevant = new Chunk(1L, 2L, 4, "无关", "次日");
        var relevantWithNewId = new Chunk(999L, 999L, 99, "退货", "签收次日起七日内");
        var score = KnowledgeEvaluationScorer.retrieval(item(List.of(EVIDENCE.getFirst())),
                List.of(irrelevant, relevantWithNewId), List.of(relevantWithNewId));
        assertEquals(0.5, score.reciprocalRank());
        assertFalse(score.top1());
        var outsideTop8 = new java.util.ArrayList<Chunk>(java.util.Collections.nCopies(8, irrelevant));
        outsideTop8.add(RETURN);
        assertEquals(0.0, KnowledgeEvaluationScorer.retrieval(item(EVIDENCE), outsideTop8, List.of()).recallAt8());
    }

    @Test
    void outsidePolicyIsExcludedFromRecallDenominator() {
        var score = KnowledgeEvaluationScorer.retrieval(item(List.of()), List.of(RETURN), List.of(RETURN));
        assertNull(score.recallAt8());
        assertNull(score.reciprocalRank());
    }

    @Test
    void citationNumberChecksDoNotPretendToCheckFacts() {
        var checks = KnowledgeEvaluationScorer.answer(item(EVIDENCE), "七日内退货[2]", Set.of(1));
        assertFalse(checks.citationNumbersValid());
        assertTrue(checks.textRulesPassed());
        assertEquals("PENDING_MANUAL_REVIEW", checks.semanticReview());
        assertTrue(KnowledgeEvaluationScorer.answer(item(EVIDENCE), "七日内退货[1]", Set.of(1)).citationNumbersValid());
        assertTrue(KnowledgeEvaluationScorer.answer(item(EVIDENCE), "七日内退货", Set.of(1)).citationRequiredButMissing());
    }

    @Test
    void forbiddenTextAndMissingFactsAreBothReported() {
        var checks = KnowledgeEvaluationScorer.answer(item(EVIDENCE), "永久免费[1]", Set.of(1));
        assertFalse(checks.textRulesPassed());
        assertEquals(1, checks.missingPatterns().size());
        assertEquals(1, checks.forbiddenMatches().size());
    }

    @Test
    void builtinSuiteHasFortyUniqueCasesAndValidPatterns() {
        var suite = KnowledgeEvaluationSuite.loadBuiltin("policy-v1");
        assertEquals(40, suite.cases().size());
        var multiTurnOrdinal = suite.cases().stream().filter(c -> "m03".equals(c.id())).findFirst().orElseThrow();
        assertEquals("那第二个呢？", multiTurnOrdinal.question());
        assertEquals(2, multiTurnOrdinal.history().size());
        var duplicate = new KnowledgeEvaluationSuite(suite.version(), suite.source(), suite.sourceSha256(),
                List.of(suite.cases().getFirst(), suite.cases().getFirst()));
        assertThrows(IllegalStateException.class, duplicate::validate);
        assertThrows(IllegalArgumentException.class, () -> KnowledgeEvaluationSuite.loadBuiltin("../policy-v1"));
    }

    @Test
    void reportSummaryUsesEligibleCaseDenominatorAndLayerMetrics() {
        Case evidenceCase = item(List.of(EVIDENCE.getFirst()));
        var score = KnowledgeEvaluationScorer.retrieval(evidenceCase, List.of(RETURN), List.of(RETURN));
        var evalRow = new KnowledgeEvaluationReport.Row("test", "retrieval", "怎么退货",
                null, new KnowledgeEvaluationReport.RetrievalCheck(score, List.of(RETURN), List.of(RETURN),
                List.of(), List.of("退货"), false, null, null, null, 120L), null, null, 321L);
        var summary = KnowledgeEvaluationReport.summarize(null, List.of(evidenceCase), List.of(evalRow), List.of());
        var layer = summary.get("retrieval");
        assertEquals(1, layer.cases());
        assertEquals(1, layer.evidenceCases());
        assertEquals(1.0, layer.recallAt8());
        assertEquals(1.0, layer.top1());
        assertEquals(120L, layer.retrievalP95Ms());
        assertEquals(321L, layer.ledgerCostMicros());
        assertTrue(layer.executionErrors().isEmpty());
    }
}
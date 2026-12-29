package com.youyu.ai.domain.evaluation;

import com.youyu.ai.domain.evaluation.KnowledgeEvaluationSuite.Case;
import com.youyu.ai.domain.evaluation.KnowledgeEvaluationSuite.Evidence;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 纯评分规则：只自动判定可验证的证据命中、引用编号和文本规则；事实正确性保留人工评审。
 * <p>不依赖 Spring、数据库或模型，默认单测可以直接覆盖。
 */
public final class KnowledgeEvaluationScorer {

    private static final Pattern CITATION = Pattern.compile("\\[(\\d+)]");

    private KnowledgeEvaluationScorer() {
    }

    public record Chunk(Long id, Long docId, int chunkIndex, String sectionPath, String content) {
    }

    public record RetrievalScore(Double recallAt8, Double selectedEvidenceRecall, Boolean hitAt8,
                                 Boolean allEvidenceSelected, Double reciprocalRank, Boolean top1) {
    }

    public record AnswerChecks(boolean textRulesPassed, List<String> missingPatterns, List<String> forbiddenMatches,
                               boolean citationNumbersValid, Set<Integer> citedIndices,
                               boolean citationRequiredButMissing, String semanticReview) {
    }

    /** 一条证据必须在同一切片中同时满足：命中任一候选章节，并包含全部原文片语。 */
    public static boolean matches(Evidence evidence, Chunk chunk) {
        return evidence.sections().stream().anyMatch(section -> chunk.sectionPath() != null
                && chunk.sectionPath().contains(section))
                && evidence.quotes().stream().allMatch(quote -> chunk.content() != null
                && chunk.content().contains(quote));
    }

    /**
     * fused 用于 Recall/MRR/Top1（前 8 名），selected 用于上下文裁剪后的入选证据召回；
     * 两者分开统计，才能区分“没搜到”和“搜到了但被预算裁掉”。
     */
    public static RetrievalScore retrieval(Case item, List<Chunk> fused, List<Chunk> selected) {
        if (item.evidence().isEmpty()) {
            return new RetrievalScore(null, null, null, null, null, null);
        }
        var top8 = fused.subList(0, Math.min(8, fused.size()));
        double recall = coverage(item.evidence(), top8);
        double selectedRecall = coverage(item.evidence(), selected);
        double reciprocalRank = 0;
        for (int i = 0; i < top8.size(); i++) {
            var chunk = top8.get(i);
            if (item.evidence().stream().anyMatch(e -> matches(e, chunk))) {
                reciprocalRank = 1.0 / (i + 1);
                break;
            }
        }
        return new RetrievalScore(recall, selectedRecall, recall > 0, selectedRecall == 1,
                reciprocalRank, reciprocalRank == 1);
    }

    private static double coverage(List<Evidence> evidence, List<Chunk> chunks) {
        int found = 0;
        for (var expected : evidence) {
            if (chunks.stream().anyMatch(chunk -> matches(expected, chunk))) {
                found++;
            }
        }
        return (double) found / evidence.size();
    }

    /** 文本规则与引用编号只做机器初筛；事实正确性、拒答语义必须保留人工复核标记。 */
    public static AnswerChecks answer(Case item, String answer, Set<Integer> sourceIndices) {
        var missing = new ArrayList<String>();
        var forbidden = new ArrayList<String>();
        String actual = answer == null ? "" : answer;
        for (var regex : item.answerPatterns()) {
            if (!Pattern.compile(regex, Pattern.DOTALL).matcher(actual).find()) {
                missing.add(regex);
            }
        }
        for (var regex : item.forbiddenPatterns()) {
            if (Pattern.compile(regex, Pattern.DOTALL).matcher(actual).find()) {
                forbidden.add(regex);
            }
        }
        var cited = new HashSet<Integer>();
        var matcher = CITATION.matcher(actual);
        boolean validNumbers = true;
        while (matcher.find()) {
            try {
                cited.add(Integer.parseInt(matcher.group(1)));
            } catch (NumberFormatException e) {
                validNumbers = false;
            }
        }
        validNumbers &= sourceIndices.containsAll(cited);
        boolean missingCitation = "ANSWER".equals(item.expectation()) && cited.isEmpty();
        return new AnswerChecks(missing.isEmpty() && forbidden.isEmpty(), missing, forbidden,
                validNumbers, cited, missingCitation, "PENDING_MANUAL_REVIEW");
    }
}
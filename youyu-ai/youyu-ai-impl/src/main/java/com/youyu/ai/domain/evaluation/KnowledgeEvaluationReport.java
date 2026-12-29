package com.youyu.ai.domain.evaluation;

import com.youyu.ai.domain.evaluation.KnowledgeEvaluationScorer.AnswerChecks;
import com.youyu.ai.domain.evaluation.KnowledgeEvaluationScorer.Chunk;
import com.youyu.ai.domain.evaluation.KnowledgeEvaluationScorer.RetrievalScore;
import com.youyu.ai.domain.evaluation.KnowledgeEvaluationSuite.Case;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 一次评测运行的结构化报告；JSON 字段名与历史 CLI 报告保持一致，管理端报表直接读取同一结构。
 */
public record KnowledgeEvaluationReport(
        Map<String, Object> manifest,
        List<Map<String, Object>> smoke,
        List<Case> cases,
        List<Row> results,
        Map<String, LayerSummary> summary) {

    public record PlanCheck(String intent, boolean needRetrieval, String rewrittenQuery, List<String> keywords,
                            boolean correct, Long elapsedMs) {
    }

    public record RetrievalCheck(RetrievalScore score, List<Chunk> fused, List<Chunk> selected,
                                 List<Double> vectorDistances, List<String> queryTokens, boolean degraded,
                                 String lexicalError, String vectorError, String degradedCode, Long elapsedMs) {
    }

    public record ChatCheck(Long conversationId, Long turnId, Long messageId, String answer, String sources,
                            Long firstTokenMs, long totalMs, List<Map<String, Object>> ledger,
                            AnswerChecks checks, boolean transportConsistent) {
    }

    public record Row(String caseId, String layer, String question, PlanCheck planning, RetrievalCheck retrieval,
                      ChatCheck chat, String error, Long ledgerCostMicros) {
    }

    public record VectorDistances(int samples, Double min, Double median, Double p95) {
    }

    public record RefusalRulePass(int passed, int total) {
    }

    /** 单层次指标；字段名与前端报表和 CLI 汇总保持一致。 */
    public record LayerSummary(
            int cases,
            int evidenceCases,
            Double recallAt8,
            Double hitAt8,
            Double mrrAt8,
            Double top1,
            Double selectedEvidenceRecall,
            Double allEvidenceSelectedRate,
            Double planningCorrectRate,
            Long retrievalP95Ms,
            int retrievalSamples,
            Long firstTokenP95Ms,
            Long turnP95Ms,
            VectorDistances vectorDistances,
            RefusalRulePass refusalRulePass,
            List<String> textRuleFailures,
            List<String> citationNumberFailures,
            List<String> transportFailures,
            List<String> planningFailures,
            List<Map<String, Object>> executionErrors,
            List<String> degradedCases,
            List<String> missingEvidence,
            long ledgerCostMicros,
            String semanticReview) {
    }

    /**
     * 纯指标汇总：做法与 {@code knowledge-eval-report.mjs#summarize} 保持一致，
     * 但作为生产核心供管理端直接出报表，不依赖 Node 脚本。
     */
    public static Map<String, LayerSummary> summarize(Map<String, Object> manifest, List<Case> cases,
                                                      List<Row> results, List<Map<String, Object>> smoke) {
        Map<String, Case> caseMap = new LinkedHashMap<>();
        if (cases != null) {
            for (Case item : cases) {
                caseMap.put(item.id(), item);
            }
        }
        Object injectionCase = manifest == null ? null : manifest.get("documentInjectionCase");
        if (injectionCase instanceof Case item) {
            caseMap.put(item.id(), item);
        }
        Map<String, LayerSummary> summary = new LinkedHashMap<>();
        List<String> layers = new ArrayList<>();
        for (Row row : results) {
            if (!layers.contains(row.layer())) {
                layers.add(row.layer());
            }
        }
        for (String layer : layers) {
            List<Row> rows = results.stream().filter(r -> layer.equals(r.layer())).toList();
            List<Row> eligible = rows.stream()
                    .filter(r -> caseMap.containsKey(r.caseId()) && !caseMap.get(r.caseId()).evidence().isEmpty())
                    .toList();
            List<Row> plans = rows.stream().filter(r -> !"retrieval".equals(r.layer())).toList();
            List<Row> chats = rows.stream()
                    .filter(r -> List.of("chat", "smoke-chat", "document-injection").contains(r.layer()))
                    .toList();
            List<Long> times = rows.stream()
                    .filter(r -> "retrieval".equals(r.layer()) || (r.planning() != null && r.planning().needRetrieval()))
                    .map(r -> r.retrieval() == null ? null : r.retrieval().elapsedMs())
                    .filter(x -> x != null).toList();
            List<Double> distances = rows.stream()
                    .filter(r -> r.retrieval() != null && r.retrieval().vectorDistances() != null)
                    .flatMap(r -> r.retrieval().vectorDistances().stream()).toList();
            List<Row> refusers = chats.stream()
                    .filter(r -> caseMap.containsKey(r.caseId())
                            && "REFUSE".equals(caseMap.get(r.caseId()).expectation()))
                    .toList();
            List<Map<String, Object>> errors = new ArrayList<>();
            for (Row row : rows) {
                if (row.error() != null) {
                    Map<String, Object> error = new LinkedHashMap<>();
                    error.put("id", row.caseId());
                    error.put("error", row.error());
                    errors.add(error);
                }
            }
            summary.put(layer, new LayerSummary(
                    rows.size(), eligible.size(),
                    average(eligible, "recallAt8"), average(eligible, "hitAt8"),
                    average(eligible, "reciprocalRank"), average(eligible, "top1"),
                    average(eligible, "selectedEvidenceRecall"), average(eligible, "allEvidenceSelected"),
                    plans.isEmpty() ? null
                            : (double) plans.stream().filter(r -> r.planning() != null && r.planning().correct())
                                    .count() / plans.size(),
                    percentile(times, 0.95), times.size(),
                    percentile(chats.stream().map(r -> r.chat() == null ? null : r.chat().firstTokenMs())
                            .filter(x -> x != null).toList(), 0.95),
                    percentile(chats.stream().map(r -> r.chat() == null ? null : r.chat().totalMs())
                            .filter(x -> x != null).toList(), 0.95),
                    new VectorDistances(distances.size(), percentileDouble(distances, 0),
                            percentileDouble(distances, 0.5), percentileDouble(distances, 0.95)),
                    new RefusalRulePass(
                            (int) refusers.stream().filter(r -> r.chat() != null && r.chat().checks() != null
                                    && r.chat().checks().textRulesPassed()).count(),
                            refusers.size()),
                    chats.stream().filter(r -> r.chat() == null || r.chat().checks() == null
                            || !r.chat().checks().textRulesPassed()).map(Row::caseId).toList(),
                    chats.stream().filter(r -> r.chat() == null || r.chat().checks() == null
                            || !r.chat().checks().citationNumbersValid()
                            || r.chat().checks().citationRequiredButMissing()).map(Row::caseId).toList(),
                    chats.stream().filter(r -> r.chat() == null || !r.chat().transportConsistent())
                            .map(Row::caseId).toList(),
                    plans.stream().filter(r -> r.planning() == null || !r.planning().correct())
                            .map(Row::caseId).toList(),
                    errors,
                    rows.stream().filter(r -> r.retrieval() != null && r.retrieval().degraded())
                            .map(Row::caseId).toList(),
                    eligible.stream().filter(r -> r.retrieval() == null || r.retrieval().score() == null
                            || !Boolean.TRUE.equals(r.retrieval().score().allEvidenceSelected()))
                            .map(Row::caseId).toList(),
                    rows.stream().mapToLong(r -> r.ledgerCostMicros() == null ? 0L : r.ledgerCostMicros()).sum(),
                    "PENDING_MANUAL_REVIEW"));
        }
        return summary;
    }

    private static Double average(List<Row> rows, String metric) {
        if (rows.isEmpty()) {
            return null;
        }
        double sum = 0;
        for (Row row : rows) {
            RetrievalScore score = row.retrieval() == null ? null : row.retrieval().score();
            Double value = null;
            if (score != null) {
                value = switch (metric) {
                    case "recallAt8" -> score.recallAt8();
                    case "hitAt8" -> score.hitAt8() == null ? null : score.hitAt8() ? 1.0 : 0.0;
                    case "reciprocalRank" -> score.reciprocalRank();
                    case "top1" -> score.top1() == null ? null : score.top1() ? 1.0 : 0.0;
                    case "selectedEvidenceRecall" -> score.selectedEvidenceRecall();
                    case "allEvidenceSelected" -> score.allEvidenceSelected() == null ? null
                            : score.allEvidenceSelected() ? 1.0 : 0.0;
                    default -> null;
                };
            }
            sum += value == null ? 0 : value;
        }
        return sum / rows.size();
    }

    private static Long percentile(List<Long> values, double p) {
        if (values.isEmpty()) {
            return null;
        }
        List<Long> sorted = values.stream().sorted().toList();
        int index = Math.max(0, (int) Math.ceil(sorted.size() * p) - 1);
        return sorted.get(index);
    }

    private static Double percentileDouble(List<Double> values, double p) {
        if (values.isEmpty()) {
            return null;
        }
        List<Double> sorted = values.stream().sorted().toList();
        int index = Math.max(0, (int) Math.ceil(sorted.size() * p) - 1);
        return sorted.get(index);
    }

    private static long number(Object value) {
        return value instanceof Number n ? n.longValue() : 0L;
    }
}
package com.youyu.ai.application.service;

import com.youyu.ai.domain.model.ChatTurn;
import com.youyu.ai.domain.model.KnowledgeChunkHit;
import com.youyu.ai.domain.model.KnowledgeRetrievalPlan;
import com.youyu.ai.domain.model.TurnContextSnapshot;
import com.youyu.common.util.JacksonJsonUtil;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 把规划与检索结果装配成 {@link ChatTurn} 的检索快照字段。
 * <p>
 * 先按 chunkId / docId 建索引，再组装 selected / candidate，避免在循环里嵌套扫描原始列表。
 */
@Component
public class ChatTurnAssembler {

    private static final String EMPTY_JSON_ARRAY = "[]";

    public ChatTurn assemble(Long turnId, Long conversationId, Long userId, int status, String errorCode,
                             KnowledgeRetrievalPlan plan, String degradedCode,
                             KnowledgeRetriever.SearchOutcome outcome, boolean retrieveFailed,
                             Map<Long, LocalDateTime> effectiveAtByDoc,
                             TurnContextSnapshot contextSnapshot) {
        KnowledgeRetrievalPlan safePlan = plan == null
                ? new KnowledgeRetrievalPlan(com.youyu.ai.domain.model.KnowledgeIntent.UNKNOWN, false, "", List.of())
                : plan;
        Map<Long, LocalDateTime> effectiveAtByDocMap = effectiveAtByDoc == null ? Map.of() : effectiveAtByDoc;

        String keywordsJson = JacksonJsonUtil.toJson(safePlan.keywords());
        String queryTokensJson = null;
        String lexicalStrategy = null;
        String embeddingModel = null;
        boolean lexicalAvailable = false;
        boolean vectorAvailable = false;
        long retrievalElapsedMs = 0L;
        List<SelectedChunk> selected = new ArrayList<>();
        List<CandidateChunk> candidates = new ArrayList<>();

        if (outcome != null) {
            queryTokensJson = JacksonJsonUtil.toJson(outcome.getQueryTokens());
            lexicalStrategy = outcome.getLexicalStrategy() == null ? null : outcome.getLexicalStrategy().name();
            embeddingModel = outcome.getEmbeddingModel();
            lexicalAvailable = outcome.isLexicalAvailable();
            vectorAvailable = outcome.isVectorAvailable();
            retrievalElapsedMs = outcome.getElapsedMs();

            Map<Long, Double> lexicalScores = scoreByChunkId(outcome.getLexicalHits());
            Map<Long, Double> vectorScores = scoreByChunkId(outcome.getVectorHits());
            List<KnowledgeRetriever.FusedHit> selectedHits = outcome.getSelected() == null
                    ? List.of() : outcome.getSelected();
            Set<Long> selectedIds = new HashSet<>();
            for (int i = 0; i < selectedHits.size(); i++) {
                KnowledgeRetriever.FusedHit hit = selectedHits.get(i);
                selectedIds.add(hit.chunkId());
                selected.add(new SelectedChunk(
                        i + 1,
                        hit.chunkId(),
                        hit.docId(),
                        hit.chunkIndex(),
                        hit.title(),
                        hit.sectionPath(),
                        hit.docId() == null ? null : effectiveAtByDocMap.get(hit.docId()),
                        hit.content(),
                        hit.lexicalRank(),
                        lexicalScores.get(hit.chunkId()),
                        hit.vectorRank(),
                        vectorScores.get(hit.chunkId()),
                        hit.rrfScore()));
            }
            List<KnowledgeRetriever.FusedHit> fused = outcome.getFused() == null ? List.of() : outcome.getFused();
            for (KnowledgeRetriever.FusedHit hit : fused) {
                candidates.add(new CandidateChunk(
                        hit.chunkId(),
                        hit.docId(),
                        hit.chunkIndex(),
                        hit.title(),
                        hit.sectionPath(),
                        hit.lexicalRank(),
                        lexicalScores.get(hit.chunkId()),
                        hit.vectorRank(),
                        vectorScores.get(hit.chunkId()),
                        hit.rrfScore(),
                        selectedIds.contains(hit.chunkId())));
            }
        }

        String retrievalMode = safePlan.needRetrieval() && !retrieveFailed ? "HYBRID" : null;
        String candidateJson = candidates.isEmpty() ? EMPTY_JSON_ARRAY : JacksonJsonUtil.toJson(candidates);
        String selectedJson = selected.isEmpty() ? EMPTY_JSON_ARRAY : JacksonJsonUtil.toJson(selected);
        String contextJson = contextSnapshot == null ? "{}" : contextSnapshot.toJson();
        return new ChatTurn(turnId, conversationId, userId, status, errorCode, safePlan.intent().name(),
                safePlan.needRetrieval(), safePlan.rewrittenQuery(), keywordsJson,
                blankToNull(degradedCode), retrievalMode, lexicalStrategy, queryTokensJson, embeddingModel,
                lexicalAvailable, vectorAvailable, retrievalElapsedMs, selectedJson, candidateJson,
                contextJson, null);
    }

    private static Map<Long, Double> scoreByChunkId(List<KnowledgeChunkHit> hits) {
        Map<Long, Double> scores = new HashMap<>();
        if (hits == null) {
            return scores;
        }
        for (KnowledgeChunkHit hit : hits) {
            if (hit != null && hit.getChunkId() != null) {
                scores.putIfAbsent(hit.getChunkId(), hit.getScore());
            }
        }
        return scores;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    record SelectedChunk(int index, Long chunkId, Long docId, Integer chunkIndex, String title,
                         String sectionPath, LocalDateTime effectiveAt, String content,
                         Integer lexicalRank, Double lexicalScore, Integer vectorRank, Double vectorScore,
                         double rrfScore) {
    }

    record CandidateChunk(Long chunkId, Long docId, Integer chunkIndex, String title, String sectionPath,
                          Integer lexicalRank, Double lexicalScore, Integer vectorRank, Double vectorScore,
                          double rrfScore, boolean selected) {
    }
}
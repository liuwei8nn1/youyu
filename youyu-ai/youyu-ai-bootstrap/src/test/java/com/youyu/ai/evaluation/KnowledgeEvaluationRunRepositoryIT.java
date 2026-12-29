package com.youyu.ai.evaluation;

import com.youyu.ai.domain.model.KnowledgeEvaluationRun;
import com.youyu.ai.domain.repository.KnowledgeEvaluationRunRepository;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 评测运行记录仓储的真实 DB 冒烟（IT，默认不执行，不调用模型）：
 * 验证状态认领、进度、成功/失败终态 SQL 与领域模型转换。
 */
@SpringBootTest(classes = KnowledgeEvaluationIT.Application.class,
        webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.config.location=classpath:application-dev.yml",
        "spring.profiles.active=dev",
        "spring.application.name=ai-knowledge-evaluation-repo",
        "spring.ai.model.chat=none", "spring.ai.model.embedding=none",
        "spring.ai.model.embedding.text=none", "spring.ai.model.embedding.multimodal=none",
        "spring.ai.model.image=none", "spring.ai.model.moderation=none",
        "spring.ai.model.audio.speech=none", "spring.ai.model.audio.transcription=none"
})
class KnowledgeEvaluationRunRepositoryIT {

    @Resource
    private KnowledgeEvaluationRunRepository repository;

    @Test
    @Transactional // 认领 SQL 是全局扫描，放进测试事务并在结束回滚，不能把开发库真实排队任务改成 RUNNING
    void lifecycleSqlWorks() {
        KnowledgeEvaluationRun run = KnowledgeEvaluationRun.create("repo-it", 2L, "示例政策",
                KnowledgeEvaluationRun.SCOPE_DOC, null,
                "policy-v1", "a".repeat(64), "b".repeat(64), "retrieval", "{}", null, 2);
        Long id = repository.save(run);
        assertNotNull(id);
        List<Long> claimed = repository.claimPending(10, LocalDateTime.now());
        assertTrue(claimed.contains(id));
        assertEquals(1, repository.updateProgress(id, 1, 2, LocalDateTime.now()));
        assertEquals(1, repository.markSuccess(id, "{\"layer\":{}}", "{\"manifest\":{}}", LocalDateTime.now()));
        var loaded = repository.findById(id).orElseThrow();
        assertEquals(KnowledgeEvaluationRun.STATUS_SUCCESS, loaded.getStatus());
        assertEquals(1, loaded.getProgressCurrent());
        assertEquals("{\"manifest\":{}}", loaded.getReportJson());
        assertTrue(repository.findRecentSummaries(5).stream().anyMatch(r -> id.equals(r.getId())
                && "repo-it".equals(r.getName())));
    }
}
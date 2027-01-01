package com.youyu.ai.evaluation;

import com.youyu.ai.application.config.EvaluationProperties;
import com.youyu.ai.application.service.KnowledgeEvaluationEngine;
import com.youyu.ai.domain.evaluation.KnowledgeEvaluationReport;
import com.youyu.ai.domain.evaluation.KnowledgeEvaluationSuite;
import com.youyu.ai.domain.repository.AiKnowledgeDocRepository;
import com.youyu.auth.api.client.AuthFeignClient;
import com.youyu.basics.api.file.FileFeignClient;
import com.youyu.basics.api.meta.MetaFeignClient;
import com.youyu.basics.api.operlog.OperLogFeignClient;
import com.youyu.common.util.JacksonJsonUtil;
import com.youyu.order.api.client.OrderFeignClient;
import com.youyu.product.api.client.ProductFeignClient;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 显式运行的真实环境评测 CLI 适配器：只负责读环境变量、找固定资料、写 report.json；
 * 真正的评测编排复用生产 {@link KnowledgeEvaluationEngine}，与管理端后台评测走同一套逻辑。
 * <p>
 * 类名以 IT 结尾不被 Surefire 默认扫描；这里再加一道环境变量闸门，防止 IDE 误点触发付费评测。
 */
@SpringBootTest(classes = KnowledgeEvaluationIT.Application.class,
        webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.config.location=classpath:application-dev.yml",
        "spring.profiles.active=dev",
        "spring.application.name=ai-knowledge-evaluation",
        "spring.ai.model.chat=none", "spring.ai.model.embedding=none",
        "spring.ai.model.embedding.text=none", "spring.ai.model.embedding.multimodal=none",
        "spring.ai.model.image=none", "spring.ai.model.moderation=none",
        "spring.ai.model.audio.speech=none", "spring.ai.model.audio.transcription=none",
        "logging.level.com.youyu.ai=INFO", "logging.level.org.springframework.ai=INFO"
})
class KnowledgeEvaluationIT {

    @Autowired
    private KnowledgeEvaluationEngine engine;

    @Autowired
    private AiKnowledgeDocRepository docRepository;

    @Autowired
    private EvaluationProperties properties;

    @Test
    void evaluate() throws Exception {
        // 类名以 IT 结尾不被 Surefire 默认扫描；这里再加一道环境变量闸门，防止 IDE 误点触发付费评测。
        assertEquals("true", System.getenv("KNOWLEDGE_EVAL_ENABLED"),
                "Use node docs/agents/scripts/knowledge-eval.mjs to run paid evaluations explicitly");

        Path output = Path.of(System.getenv("KNOWLEDGE_EVAL_OUTPUT"));
        Files.createDirectories(output);
        String mode = System.getenv("KNOWLEDGE_EVAL_MODE");
        String root = System.getenv("KNOWLEDGE_EVAL_ROOT");
        KnowledgeEvaluationSuite suite = KnowledgeEvaluationSuite.loadBuiltin("policy-v1");
        String source = Files.readString(Path.of(root).resolve(suite.source()), StandardCharsets.UTF_8)
                .replace("\r\n", "\n");
        var doc = docRepository.findByContentHash(suite.sourceSha256())
                .orElseThrow(() -> new IllegalStateException(
                        "Upload the pinned LF-normalized policy source before evaluation"));
        List<String> caseIds = parseCaseIds(System.getenv("KNOWLEDGE_EVAL_CASES"));

        KnowledgeEvaluationReport report = engine.run(new KnowledgeEvaluationEngine.Request(
                doc.getId(), null, suite, mode, caseIds, properties.getUserId(),
                List.of("smoke", "all").contains(mode),
                List.of("smoke", "chat", "all").contains(mode),
                source, null));

        Files.writeString(output.resolve("report.json"), JacksonJsonUtil.toPrettyJson(report),
                StandardCharsets.UTF_8);
        assertTrue(Boolean.TRUE.equals(report.manifest().get("completed")),
                "Evaluation failed: " + report.manifest().get("fatalErrorMessage"));
        assertTrue(report.results().stream().noneMatch(row -> row.error() != null),
                "Execution errors: see report.json");
        assertFalse(report.manifest().keySet().stream().anyMatch(key -> key.startsWith("cleanupError:")),
                "Cleanup errors: see report.json");
    }

    private static List<String> parseCaseIds(String filter) {
        if (filter == null || filter.isBlank()) {
            return null;
        }
        return List.of(filter.split(","));
    }

    /** 与服务共用生产 Bean，排除 HTTP 入口和定时任务，不认领其他资料、不启动聚合作业。 */
    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @ComponentScan(basePackages = {"com.youyu.ai.application", "com.youyu.ai.domain",
            "com.youyu.ai.infrastructure", "com.youyu.ai.interfaces.converter"})
    @MapperScan("com.youyu.ai.infrastructure.persistence.mapper")
    @EnableFeignClients(clients = {AuthFeignClient.class, OperLogFeignClient.class,
            OrderFeignClient.class, ProductFeignClient.class, FileFeignClient.class, MetaFeignClient.class})
    static class Application {
    }
}
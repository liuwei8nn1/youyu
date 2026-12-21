package com.youyu.ai.domain.service.normalize;

import com.youyu.ai.domain.model.KnowledgeErrorCode;
import com.youyu.ai.domain.model.KnowledgeProcessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 归一化器注册表：按扩展名分发到对应的 {@link DocumentNormalizer}。
 * <p>
 * Spring 自动注入所有 Normalizer Bean；新增格式只需要新增一个 Bean，本类与切块 / 检索 / 接口均无需修改。
 */
@Slf4j
@Component
public class DocumentNormalizerRegistry {

    private final Map<String, DocumentNormalizer> normalizers = new LinkedHashMap<>();

    public DocumentNormalizerRegistry(List<DocumentNormalizer> beans) {
        for (DocumentNormalizer normalizer : beans) {
            normalizers.put(normalizer.extension().toLowerCase(Locale.ROOT), normalizer);
        }
        log.info("知识库文档归一化器已注册: {}", normalizers.keySet());
    }

    public boolean supports(String ext) {
        return ext != null && normalizers.containsKey(ext.toLowerCase(Locale.ROOT));
    }

    /**
     * 当前已注册归一化器支持的扩展名（小写、有序）：上传白名单直接以此为准，不再单独维护配置。
     */
    public List<String> supportedExtensions() {
        return normalizers.keySet().stream().sorted().toList();
    }

    public NormalizedDocument normalize(String ext, byte[] bytes, String title) {
        DocumentNormalizer normalizer = ext == null ? null : normalizers.get(ext.toLowerCase(Locale.ROOT));
        if (normalizer == null) {
            throw new KnowledgeProcessException(KnowledgeErrorCode.PARSE_FAILED,
                    "No document normalizer for extension: " + ext);
        }
        try {
            return normalizer.normalize(bytes, title);
        } catch (KnowledgeProcessException e) {
            throw e;
        } catch (RuntimeException e) {
            log.warn("文档归一化失败: ext={}, title={}", ext, title, e);
            throw new KnowledgeProcessException(KnowledgeErrorCode.PARSE_FAILED, "Document normalize failed", e);
        }
    }
}
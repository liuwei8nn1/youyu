package com.youyu.ai.interfaces.converter;

import com.youyu.ai.application.service.KnowledgeRetriever;
import com.youyu.ai.domain.model.AiKnowledgeChunk;
import com.youyu.ai.domain.model.AiKnowledgeDoc;
import com.youyu.ai.domain.model.KnowledgeChunkHit;
import com.youyu.ai.interfaces.vo.KnowledgeDebugVO;
import com.youyu.ai.interfaces.vo.KnowledgeDetailVO;
import com.youyu.ai.interfaces.vo.KnowledgeDocVO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

/**
 * 知识库读模型转换器（管理端资料列表 / 详情 / 检索调试台）。
 * <p>
 * 同名字段由 MapStruct 生成；失败原因文案、stale / searchable、预览截断、切块参数展开等派生字段走表达式。
 */
@Mapper
public interface KnowledgeVoConverter {

    KnowledgeVoConverter INSTANCE = Mappers.getMapper(KnowledgeVoConverter.class);

    @Mapping(target = "kbName", ignore = true)
    @Mapping(target = "errorMessage", expression = "java(KnowledgeVoSupport.errorMessage(doc.getErrorCode()))")
    @Mapping(target = "stale", expression = "java(doc.isStale(currentEmbeddingModel))")
    KnowledgeDocVO toDocVO(AiKnowledgeDoc doc, String currentEmbeddingModel);

    @Mapping(target = "kbName", ignore = true)
    @Mapping(target = "errorMessage", expression = "java(KnowledgeVoSupport.errorMessage(doc.getErrorCode()))")
    @Mapping(target = "stale", expression = "java(doc.isStale(currentEmbeddingModel))")
    @Mapping(target = "searchable", expression = "java(doc.isSearchable() && currentEmbeddingModel != null"
            + " && currentEmbeddingModel.equals(doc.getEmbeddingModel()))")
    @Mapping(target = "targetChars", expression = "java(doc.getChunkParams().targetChars())")
    @Mapping(target = "maxChars", expression = "java(doc.getChunkParams().maxChars())")
    @Mapping(target = "overlapChars", expression = "java(doc.getChunkParams().overlapChars())")
    @Mapping(target = "minChars", expression = "java(doc.getChunkParams().minChars())")
    @Mapping(target = "rawTextPreview",
            expression = "java(KnowledgeVoSupport.truncate(doc.getRawText(), KnowledgeVoSupport.RAW_TEXT_PREVIEW_CHARS))")
    @Mapping(target = "chunkTotal", ignore = true)
    @Mapping(target = "page", ignore = true)
    @Mapping(target = "size", ignore = true)
    @Mapping(target = "chunks", ignore = true)
    KnowledgeDetailVO toDetailVO(AiKnowledgeDoc doc, String currentEmbeddingModel);

    @Mapping(source = "id", target = "chunkId")
    @Mapping(target = "content",
            expression = "java(KnowledgeVoSupport.truncate(chunk.getContent(), KnowledgeVoSupport.CHUNK_PREVIEW_CHARS))")
    KnowledgeDetailVO.KnowledgeChunkVO toChunkVO(AiKnowledgeChunk chunk);

    @Mapping(source = "score", target = "rank")
    KnowledgeDebugVO.LexicalHit toLexicalHit(KnowledgeChunkHit hit);

    @Mapping(source = "score", target = "distance")
    KnowledgeDebugVO.VectorHit toVectorHit(KnowledgeChunkHit hit);

    KnowledgeDebugVO.FusedHit toFusedHit(KnowledgeRetriever.FusedHit hit);

    @Mapping(target = "query", source = "query")
    @Mapping(target = "mode", source = "mode")
    @Mapping(target = "lexicalStrategy", expression = "java(outcome.getLexicalStrategy().name())")
    KnowledgeDebugVO toDebugVO(KnowledgeRetriever.SearchOutcome outcome, String query, String mode);
}

package com.youyu.basics.infrastructure.message.persistence.converter;

import com.youyu.basics.domain.message.model.Message;
import com.youyu.basics.infrastructure.message.persistence.entity.MessageDO;
import com.youyu.common.util.JacksonJsonUtil;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;
import org.mapstruct.factory.Mappers;

import java.util.List;

/**
 * 消息 持久化对象 ↔ 领域模型 转换器（仅 persistence 层使用）。
 * <p>
 * 领域模型 {@code audienceValue} 用 {@code List<String>}，落库为 JSON 字符串，这里完成双向转换。
 */
@Mapper
public interface MessageDOConverter {

    MessageDOConverter INSTANCE = Mappers.getMapper(MessageDOConverter.class);

    @Mapping(target = "audienceValue", source = "audienceValue", qualifiedByName = "listToJson")
    MessageDO toDO(Message message);

    @Mapping(target = "audienceValue", source = "audienceValue", qualifiedByName = "jsonToList")
    Message toModel(MessageDO messageDO);

    @Named("listToJson")
    static String listToJson(List<String> list) {
        return list == null ? null : JacksonJsonUtil.toJson(list);
    }

    @Named("jsonToList")
    static List<String> jsonToList(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        return JacksonJsonUtil.toList(json, String.class);
    }
}

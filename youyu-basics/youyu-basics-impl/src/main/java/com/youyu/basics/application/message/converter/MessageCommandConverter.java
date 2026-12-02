package com.youyu.basics.application.message.converter;

import com.youyu.basics.application.message.dto.MessageCreateRequest;
import com.youyu.basics.application.message.dto.MessageUpdateRequest;
import com.youyu.basics.domain.message.command.MessageCreateCmd;
import com.youyu.basics.domain.message.command.MessageEditAudienceCmd;
import com.youyu.basics.domain.message.command.MessageEditContentCmd;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * 消息写命令转换器（Request → 领域 Cmd；字段同名自动映射）。
 */
@Mapper
public interface MessageCommandConverter {

    MessageCommandConverter INSTANCE = Mappers.getMapper(MessageCommandConverter.class);

    MessageCreateCmd toCreateCmd(MessageCreateRequest request);

    MessageEditContentCmd toEditContentCmd(MessageUpdateRequest request);

    MessageEditAudienceCmd toEditAudienceCmd(MessageUpdateRequest request);
}

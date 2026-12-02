package com.youyu.basics.interfaces.message.converter;

import com.youyu.basics.domain.message.model.Message;
import com.youyu.basics.interfaces.message.vo.MessageDetailVO;
import com.youyu.basics.interfaces.message.vo.MessageVO;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * 消息 领域模型 → VO 转换器（仅 interfaces 层使用）。
 * <p>
 * 主键 / 发送方 / 商户 ID 由 MapStruct 自动完成 Long → String（前端大整数安全）。
 */
@Mapper
public interface MessageConverter {

    MessageConverter INSTANCE = Mappers.getMapper(MessageConverter.class);

    MessageVO toVO(Message message);

    MessageDetailVO toDetailVO(Message message);
}

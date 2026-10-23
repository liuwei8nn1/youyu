package com.youyu.basics.application.operlog.converter;

import com.youyu.basics.api.operlog.dto.OperLogMessage;
import com.youyu.basics.domain.operlog.model.OperLog;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * 操作日志消息 → 领域模型 转换器。
 * <p>
 * 消息体字段（module / operation / 操作人 / 时间 / 状态 ...）与领域模型同名，自动映射；
 * {@code id} / {@code createTime} 不来自消息，保持为空。
 */
@Mapper
public interface OperLogMessageConverter {

    OperLogMessageConverter INSTANCE = Mappers.getMapper(OperLogMessageConverter.class);

    OperLog toModel(OperLogMessage message);
}

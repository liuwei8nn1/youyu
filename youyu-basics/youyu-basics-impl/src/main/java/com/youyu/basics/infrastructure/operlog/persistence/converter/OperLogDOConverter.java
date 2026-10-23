package com.youyu.basics.infrastructure.operlog.persistence.converter;

import com.youyu.basics.domain.operlog.model.OperLog;
import com.youyu.basics.infrastructure.operlog.persistence.entity.OperLogDO;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * 操作日志 持久化对象 ↔ 领域模型 转换器（仅 persistence 层使用）。
 */
@Mapper
public interface OperLogDOConverter {

    OperLogDOConverter INSTANCE = Mappers.getMapper(OperLogDOConverter.class);

    OperLog toModel(OperLogDO logDO);

    OperLogDO toDO(OperLog operLog);
}

package com.youyu.basics.interfaces.operlog.converter;

import com.youyu.basics.domain.operlog.model.OperLog;
import com.youyu.basics.interfaces.operlog.vo.OperLogVO;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * 操作日志 领域模型 → VO 转换器（仅 interfaces 层使用）。
 * <p>
 * 主键 / 操作人 / 商户 ID 由 MapStruct 自动完成 Long → String（前端大整数安全）。
 */
@Mapper
public interface OperLogConverter {

    OperLogConverter INSTANCE = Mappers.getMapper(OperLogConverter.class);

    OperLogVO toVO(OperLog operLog);
}

package com.youyu.auth.interfaces.converter;

import com.youyu.auth.domain.model.UserDevice;
import com.youyu.auth.interfaces.vo.DeviceInfoVO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

/**
 * UserDevice → DeviceInfoVO 转换器
 * <p>
 * 属于 interfaces 层的 converter，将领域对象转为面向前端的视图对象。
 * MapStruct 自动处理 Long → String 类型转换。
 *
 * @author LiuWei
 * @since 2026/9/29
 */
@Mapper
public interface DeviceInfoConverter {

    DeviceInfoConverter INSTANCE = Mappers.getMapper(DeviceInfoConverter.class);

    @Mapping(source = "id", target = "id")
    @Mapping(source = "id", target = "deviceId")
    DeviceInfoVO toVO(UserDevice device);
}
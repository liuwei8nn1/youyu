package com.youyu.basics.application.file.converter;

import com.youyu.basics.api.file.dto.DownloadRecordRequest;
import com.youyu.basics.api.file.dto.DownloadRecordVO;
import com.youyu.basics.infrastructure.file.entity.DownloadRecordDO;
import org.mapstruct.BeanMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

/**
 * 下载中心记录转换器：创建请求 → 实体、实体 → VO。
 * <p>
 * 状态流转（initCreating / markSuccess / markFail）内聚在 {@link DownloadRecordDO} 充血方法中；
 * url 非落库字段，由应用服务凭 fileId 实时填充，转换器不负责。
 */
@Mapper
public interface DownloadRecordConverter {

    DownloadRecordConverter INSTANCE = Mappers.getMapper(DownloadRecordConverter.class);

    /**
     * 创建请求 → 记录实体（状态由应用服务 {@code initCreating()} 设置）。
     * <p>
     * 主键/审计字段由框架与数据库负责，不映射。
     */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(source = "userId", target = "userId")
    @Mapping(source = "filename", target = "filename")
    @Mapping(source = "type", target = "type")
    @Mapping(source = "subType", target = "subType")
    @Mapping(source = "remark", target = "remark")
    DownloadRecordDO toDO(DownloadRecordRequest request);

    /**
     * 记录实体 → VO（id 自动 Long → String）。
     */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(source = "id", target = "id")
    @Mapping(source = "userId", target = "userId")
    @Mapping(source = "filename", target = "filename")
    @Mapping(source = "status", target = "status")
    @Mapping(source = "size", target = "size")
    @Mapping(source = "failReason", target = "failReason")
    @Mapping(source = "type", target = "type")
    @Mapping(source = "subType", target = "subType")
    @Mapping(source = "remark", target = "remark")
    @Mapping(source = "fileId", target = "fileId")
    @Mapping(source = "createdAt", target = "createTime")
    @Mapping(source = "finishTime", target = "finishTime")
    DownloadRecordVO toVO(DownloadRecordDO record);
}

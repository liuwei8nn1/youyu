package com.youyu.basics.infrastructure.file.persistence.converter;

import com.youyu.basics.domain.file.model.FileShortLink;
import com.youyu.basics.infrastructure.file.persistence.entity.FileShortLinkDO;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * 短链 持久化对象 ↔ 领域模型 转换器（仅 persistence 层使用）。
 */
@Mapper
public interface FileShortLinkDOConverter {

    FileShortLinkDOConverter INSTANCE = Mappers.getMapper(FileShortLinkDOConverter.class);

    /**
     * DO → 领域模型。
     */
    default FileShortLink toModel(FileShortLinkDO linkDO) {
        if (linkDO == null) {
            return null;
        }
        return FileShortLink.restore(linkDO.getId(), linkDO.getCode(), linkDO.getFileId(),
                linkDO.getOwnerUserId(), linkDO.getExpireAt(), linkDO.getAccessCount(),
                linkDO.getRemark());
    }

    /**
     * 领域模型 → DO（新建用；审计字段由 MyBatis-Plus 自动填充）。
     */
    default FileShortLinkDO toDO(FileShortLink link) {
        if (link == null) {
            return null;
        }
        FileShortLinkDO linkDO = new FileShortLinkDO();
        linkDO.setCode(link.getCode());
        linkDO.setFileId(link.getFileId());
        linkDO.setOwnerUserId(link.getOwnerUserId());
        linkDO.setExpireAt(link.getExpireAt());
        linkDO.setAccessCount(link.getAccessCount() == null ? 0L : link.getAccessCount());
        linkDO.setRemark(link.getRemark());
        return linkDO;
    }
}

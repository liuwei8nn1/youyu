package com.youyu.basics.infrastructure.file.persistence.repository;

import java.util.Collection;
import java.util.List;

import com.youyu.basics.domain.file.model.File;
import com.youyu.basics.domain.file.repository.FileRepository;
import com.youyu.basics.infrastructure.file.persistence.converter.FileDOConverter;
import com.youyu.basics.infrastructure.file.persistence.entity.FileDO;
import com.youyu.basics.infrastructure.file.persistence.mapper.FileMapper;
import com.youyu.common.util.CollectionUtil;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import org.springframework.stereotype.Repository;

/**
 * 文件仓储实现：DO ↔ 领域模型互转隔离在 persistence 层。
 */
@Repository
public class FileRepositoryImpl extends com.baomidou.mybatisplus.extension.service.impl.ServiceImpl<FileMapper, FileDO> implements FileRepository {

    @Override
    public boolean save(File file) {
        return super.save(FileDOConverter.INSTANCE.toDO(file));
    }

    @Override
    public File findById(String fileId) {
        FileDO fileDO = getOne(new SmartQueryWrapper<FileDO>().eq(FileDO.FILE_ID, fileId), false);
        return FileDOConverter.INSTANCE.toModel(fileDO);
    }

    @Override
    public List<File> findByIds(Collection<String> fileIds) {
        if (fileIds == null || fileIds.isEmpty()) {
            return List.of();
        }
        return CollectionUtil.toList(list(new SmartQueryWrapper<FileDO>().in(FileDO.FILE_ID, fileIds)),
                FileDOConverter.INSTANCE::toModel);
    }

    @Override
    public void delete(String fileId) {
        remove(new SmartQueryWrapper<FileDO>().eq(FileDO.FILE_ID, fileId));
    }
}

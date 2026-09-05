package com.youyu.basics.infrastructure.file.repository;

import java.util.Collection;
import java.util.List;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.youyu.basics.domain.file.repository.FileRepository;
import com.youyu.basics.infrastructure.file.entity.FileDO;
import com.youyu.basics.infrastructure.file.mapper.FileMapper;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import org.springframework.stereotype.Repository;

/**
 * 文件仓储实现
 */
@Repository
public class FileRepositoryImpl extends com.baomidou.mybatisplus.extension.service.impl.ServiceImpl<FileMapper, FileDO> implements FileRepository {

    @Override
    public boolean save(FileDO file) {
        return super.save(file);
    }

    @Override
    public FileDO findById(String fileId) {
        return getOne(new SmartQueryWrapper<FileDO>().eq(FileDO.FILE_ID, fileId), false);
    }

    @Override
    public List<FileDO> findByIds(Collection<String> fileIds) {
        if (fileIds == null || fileIds.isEmpty()) {
            return List.of();
        }
        return list(new SmartQueryWrapper<FileDO>().in(FileDO.FILE_ID, fileIds));
    }

    @Override
    public void delete(String fileId) {
        remove(Wrappers.<FileDO>lambdaQuery().eq(FileDO::getFileId, fileId));
    }
}

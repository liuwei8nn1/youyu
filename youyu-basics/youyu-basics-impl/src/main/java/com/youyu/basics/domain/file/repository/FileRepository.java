package com.youyu.basics.domain.file.repository;

import java.util.Collection;
import java.util.List;

import com.youyu.basics.domain.file.model.File;

/**
 * 文件仓储接口（返回领域模型）
 */
public interface FileRepository {

    /**
     * 保存文件
     */
    boolean save(File file);

    /**
     * 根据ID查询文件
     */
    File findById(String fileId);

    /**
     * 按文件ID批量查询
     */
    List<File> findByIds(Collection<String> fileIds);

    /**
     * 删除文件
     */
    void delete(String fileId);
}

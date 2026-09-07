package com.youyu.basics.domain.file.repository;

import com.youyu.basics.domain.file.model.DownloadRecord;
import com.youyu.basics.domain.file.query.DownloadRecordQuery;
import com.youyu.framework.datasource.mybatis.Page;

/**
 * 下载中心记录仓储接口（返回领域模型）
 */
public interface DownloadRecordRepository {

    /**
     * 新建记录
     */
    void save(DownloadRecord record);

    /**
     * 根据主键更新
     */
    boolean updateById(DownloadRecord record);

    /**
     * 根据记录ID查询
     */
    DownloadRecord findById(String id);

    /**
     * 下载中心分页查询
     *
     * @param page  分页参数
     * @param query 查询条件（userId / type / subType）
     * @return 记录列表
     */
    Page<DownloadRecord> pageQuery(Page<?> page, DownloadRecordQuery query);
}

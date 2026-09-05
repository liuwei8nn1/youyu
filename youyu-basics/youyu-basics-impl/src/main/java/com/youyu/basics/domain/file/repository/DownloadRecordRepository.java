package com.youyu.basics.domain.file.repository;

import com.youyu.basics.domain.file.query.DownloadRecordQuery;
import com.youyu.basics.infrastructure.file.entity.DownloadRecordDO;
import com.youyu.framework.datasource.mybatis.Page;

/**
 * 下载中心记录仓储接口
 */
public interface DownloadRecordRepository {

    /**
     * 新建记录
     */
    void save(DownloadRecordDO record);

    /**
     * 根据主键更新
     */
    boolean updateById(DownloadRecordDO record);

    /**
     * 根据记录ID查询
     */
    DownloadRecordDO findById(String id);

    /**
     * 下载中心分页查询
     *
     * @param query 查询条件（userId / type / subType + 分页参数）
     * @return 记录列表
     */
    Page<DownloadRecordDO> pageQuery(DownloadRecordQuery query);

}
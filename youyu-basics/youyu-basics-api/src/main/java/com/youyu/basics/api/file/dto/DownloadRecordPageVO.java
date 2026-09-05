package com.youyu.basics.api.file.dto;

import java.util.List;

import lombok.Data;

/**
 * 下载中心分页结果。
 * <p>
 * API 层自包含的分页结构，不依赖实现层（framework）的分页类型，保持 api 轻量。
 */
@Data
public class DownloadRecordPageVO {

    /** 当前页数据 */
    private List<DownloadRecordVO> records;

    /** 总条数 */
    private long total;

    /** 页码 */
    private long pageNum;

    /** 每页条数 */
    private long pageSize;
}

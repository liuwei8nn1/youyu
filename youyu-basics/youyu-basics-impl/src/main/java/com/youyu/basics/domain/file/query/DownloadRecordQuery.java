package com.youyu.basics.domain.file.query;

/**
 * 下载中心记录查询对象（领域层，供仓储分页查询；分页参数由方法签名透传）。
 */
public record DownloadRecordQuery(Long userId, String type, String subType) {
}

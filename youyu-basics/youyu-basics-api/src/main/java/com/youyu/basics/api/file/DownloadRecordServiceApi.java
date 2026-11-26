package com.youyu.basics.api.file;

import com.youyu.basics.api.file.dto.DownloadRecordMarkFailRequest;
import com.youyu.basics.api.file.dto.DownloadRecordRequest;
import com.youyu.common.model.Result;

/**
 * 下载中心记录服务接口。
 * <p>
 * 下载记录本质上是"被管理的文件 + 归属/进度/来源（type / subType）"，
 * 因此与文件管理同属 basics file 服务。异步导出等场景经本接口登记记录、回写状态。
 * <p>
 * 记录通过 fileId 关联文件服务（file 表），<b>不落库下载地址</b>：
 * 访问 URL 由下载中心凭 fileId 实时生成，域名变更/存储迁移只改文件服务一处配置。
 * <p>
 * <b>没有 markSuccess</b>：成功回写与「存文件」是同一次调用的两半，
 * 由 {@code POST /internal/file/export-result} 一次完成，避免中间态。
 */
public interface DownloadRecordServiceApi {

    /**
     * 创建一条生成中的下载记录，返回记录ID。
     *
     * @param request 创建请求（含 userId / filename / type / subType / remark）
     * @return 记录ID
     */
    Result<String> create(DownloadRecordRequest request);

    /**
     * 标记记录失败。
     *
     * @param request 回写请求（记录ID + 失败原因）
     * @return 操作结果
     */
    Result<Boolean> markFail(DownloadRecordMarkFailRequest request);
}

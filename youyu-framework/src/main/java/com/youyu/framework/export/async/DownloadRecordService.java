package com.youyu.framework.export.async;

/**
 * 下载中心记录服务（SPI，导出侧写回契约）。
 * <p>
 * 仅供导出框架使用：创建下载任务、后台生成完成后回写地址/状态。
 * 下载中心的前端查询能力归属 basics（{@code DownloadRecordServiceApi}，含
 * {@code pageQuery}），本 SPI 刻意只保留导出侧需要的写方法，避免重复。
 * <p>
 * 记录 ID 固定为 {@link String}（basics 主键、内存占位实现均如此），不过度泛型。
 * <p>
 * 默认由 {@code youyu-starter} 提供内存占位实现兜底；引了 basics-sdk 的业务服务，
 * 会被 basics 实现自动覆盖（落 basics 的 {@code yy_download_record} 表，下载中心归口 basics 文件服务）。
 */
public interface DownloadRecordService {

    /**
     * 创建一条生成中的下载记录，返回记录ID。
     *
     * @param userId   用户ID（可为空）
     * @param filename 导出文件名（含扩展名）
     * @param type     主类型（领域，必填），如 user / order / product
     * @param subType  次类型（可空），如 user_export / user_import，用于细分来源
     * @param remark   备注（可空）
     * @return 记录ID
     */
    String create(Long userId, String filename, String type, String subType, String remark);

    /**
     * 标记记录成功，回写关联文件与大小。
     * <p>
     * 记录通过 fileId 关联文件服务；下载地址由下载中心凭 fileId 实时换取，不落库 URL，
     * 避免域名变更/存储迁移导致历史记录地址失效。
     *
     * @param id     记录ID
     * @param fileId 文件ID（{@link ExportFileStore} 上传后返回）
     * @param size   文件大小（字节）
     */
    void markSuccess(String id, String fileId, long size);

    /**
     * 标记记录失败。
     *
     * @param id     记录ID
     * @param reason 失败原因
     */
    void markFail(String id, String reason);
}
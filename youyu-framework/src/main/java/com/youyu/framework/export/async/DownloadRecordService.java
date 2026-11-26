package com.youyu.framework.export.async;

/**
 * 下载中心记录服务（SPI，导出侧写回契约）。
 * <p>
 * 仅供导出框架使用：创建下载任务、后台生成失败时回写原因。
 * <b>成功回写不在这里</b>：它与「存文件」是同一次调用的两半，见
 * {@link ExportFileStore#store(String, String, String, java.nio.file.Path, long)}。
 * <p>
 * 记录 ID 固定为 {@link String}（basics 主键），不过度泛型。
 * <p>
 * 引了 basics-sdk 的业务服务会被 basics 实现自动覆盖（落 {@code yy_download_record} 表）；
 * 未引时无实现，异步导出不可用。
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
     * 标记记录失败。
     *
     * @param id     记录ID
     * @param reason 失败原因
     */
    void markFail(String id, String reason);
}

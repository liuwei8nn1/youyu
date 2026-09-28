package com.youyu.framework.export.async;

import java.nio.file.Path;

/**
 * 导出文件存储扩展点（SPI）。
 * <p>
 * 异步导出生成本地临时文件后，通过本接口持久化到文件服务并返回文件 ID。
 * 框架本身不绑定任何文件服务实现；由承载导出能力的业务模块（或独立导出服务）提供实现，
 * 内部通常走 Feign 调用 youyu-basics 的 file 服务（multipart 流式 {@code uploadBytes}）。
 * <p>
 * 返回<b>文件 ID</b> 而非访问 URL：下载中心记录凭 fileId 关联文件，
 * 访问地址由下载中心实时换取——域名变更/存储迁移只改文件服务一处配置，
 * 且 URL 不在 yy_download_record 与 file 表重复落库。
 * <p>
 * 若未注册实现，异步导出不可用（任务提交时直接返回错误提示改用同步）。
 */
public interface ExportFileStore {

    /**
     * 存储已落盘的导出文件，返回文件服务侧的文件 ID。
     * <p>
     * 实现宜以<b>流式</b>方式上传（如 multipart + {@code File}），避免把大文件整体读入内存。
     *
     * @param originalName 原始文件名（含扩展名）
     * @param contentType  MIME 类型（可为 null）
     * @param file         已生成的本地临时文件
     * @return 文件 ID（下载中心记录凭此关联文件服务并实时换取访问地址）
     */
    String store(String originalName, String contentType, Path file);
}
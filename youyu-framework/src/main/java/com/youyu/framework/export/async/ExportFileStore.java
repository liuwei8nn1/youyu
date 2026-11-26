package com.youyu.framework.export.async;

import java.nio.file.Path;

/**
 * 导出文件存储扩展点（SPI）。
 * <p>
 * 异步导出生成本地临时文件后，通过本接口持久化到文件服务并<b>同时登记下载记录</b>，
 * 返回文件 ID。框架本身不绑定任何文件服务实现；由承载导出能力的业务模块提供实现，
 * 内部通常走 Feign 调用 youyu-basics 的 {@code /internal/file/export-result}（multipart 流式）。
 * <p>
 * 为什么把「存文件」和「回写记录」合并成一个方法：
 * 两者都打向 basics 同一个服务，分两次调用会留下「文件已上传但记录未回写」的中间态，
 * 一次调用可以让服务端在失败时把文件和记录一起回滚。
 * <p>
 * 返回<b>文件 ID</b> 而非访问 URL：下载中心记录凭 fileId 关联文件，
 * 访问地址在查询时实时生成——域名变更/存储迁移只改文件服务一处配置。
 * <p>
 * 若未注册实现，异步导出不可用（任务提交时直接返回错误提示改用同步）。
 */
public interface ExportFileStore {

    /**
     * 存储已落盘的导出文件，并把结果登记到下载记录。
     * <p>
     * 实现宜以<b>流式</b>方式上传（如 multipart + {@code File}），避免把大文件整体读入内存。
     *
     * @param recordId     下载记录ID（服务端在同一次调用里回写成功状态）
     * @param originalName 原始文件名（含扩展名）
     * @param contentType  MIME 类型（可为 null）
     * @param file         已生成的本地临时文件
     * @param size         文件大小（字节）
     * @return 文件 ID（下载中心记录凭此关联文件服务并实时生成访问地址）
     */
    String store(String recordId, String originalName, String contentType, Path file, long size);
}

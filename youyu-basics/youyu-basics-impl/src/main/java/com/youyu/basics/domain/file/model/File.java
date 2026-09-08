package com.youyu.basics.domain.file.model;

import com.youyu.basics.domain.file.gateway.FileStorageGateway;
import lombok.Getter;

/**
 * 文件领域模型（充血）。
 * <p>
 * 承载文件元信息与存储定位（storagePath / accessUrl）；
 * 持久化对象（{@code FileDO}）与领域模型的互转由 persistence 层 converter 负责。
 */
@Getter
public class File {

    /** 文件ID */
    private String fileId;
    /** 文件名称 */
    private String fileName;
    /** 文件大小（字节） */
    private Long fileSize;
    /** 文件类型（MIME） */
    private String contentType;
    /** 存储相对路径（删除时凭此定位） */
    private String storagePath;
    /** 外网访问地址 */
    private String accessUrl;

    /**
     * 上传成功后创建文件模型（新建入口）。
     *
     * @param fileId      文件ID
     * @param fileName    文件名
     * @param fileSize    内容大小（字节）
     * @param contentType MIME 类型
     * @param stored      存储结果（相对路径 + 访问地址）
     */
    public static File create(String fileId, String fileName, long fileSize, String contentType,
                              FileStorageGateway.StoredFile stored) {
        File file = new File();
        file.fileId = fileId;
        file.fileName = fileName;
        file.fileSize = fileSize;
        file.contentType = contentType;
        file.storagePath = stored.storagePath();
        file.accessUrl = stored.accessUrl();
        return file;
    }

    /**
     * 从持久化状态重建领域模型（仅 persistence converter 使用）。
     */
    public static File restore(String fileId, String fileName, Long fileSize, String contentType,
                               String storagePath, String accessUrl) {
        File file = new File();
        file.fileId = fileId;
        file.fileName = fileName;
        file.fileSize = fileSize;
        file.contentType = contentType;
        file.storagePath = storagePath;
        file.accessUrl = accessUrl;
        return file;
    }

    /**
     * 删除入口校验：有存储路径才允许删除存储文件。
     */
    public boolean hasStorage() {
        return storagePath != null && !storagePath.isBlank();
    }
}

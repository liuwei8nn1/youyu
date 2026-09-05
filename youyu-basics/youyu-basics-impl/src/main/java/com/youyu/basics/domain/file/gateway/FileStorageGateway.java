package com.youyu.basics.domain.file.gateway;

import java.io.IOException;
import java.io.InputStream;

/**
 * 文件存储端口（Gateway）。
 * <p>
 * 隔离应用层与存储实现细节（本地目录/OSS/云存储）：
 * 应用服务只依赖本端口做编排；替换存储介质时新增实现 + 配置切换即可，应用层零改动。
 */
public interface FileStorageGateway {

    /**
     * 存储结果元信息。
     *
     * @param storagePath 存储相对路径（落库，删除时凭此定位）
     * @param accessUrl   外网访问地址（落库，由实现拼接 domain）
     */
    record StoredFile(String storagePath, String accessUrl) {
    }

    /**
     * 持久化文件内容。
     * <p>
     * 实现负责关闭传入的内容流。
     *
     * @param fileId   文件ID（用于构造存储路径，保证唯一）
     * @param fileName 原始文件名（用于提取扩展名）
     * @param content  文件内容流
     * @return 存储元信息（相对路径 + 访问地址）
     */
    StoredFile store(String fileId, String fileName, InputStream content) throws IOException;

    /**
     * 删除已存储文件（按存储相对路径定位；文件不存在时静默返回）。
     */
    void delete(String storagePath);
}

package com.youyu.basics.infrastructure.file;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 文件存储配置。
 * <p>
 * 配置示例：
 * <pre>
 * youyu:
 *   file:
 *     local-dir: /data/files     # 本地文件存储绝对目录
 *     domain: https://file.example.com   # 外网访问域名（拼 accessUrl）
 * </pre>
 * 当前为本地目录存储（非 OSS）；后续可扩展 OSS 实现。
 */
@Data
@Component
@ConfigurationProperties(prefix = "youyu.file")
public class FileStorageProperties {

    /**
     * 本地文件存储绝对目录。
     */
    private String localDir = "./upload";

    /**
     * 外网访问域名，用于拼接文件访问 URL（如 https://file.example.com）。
     * accessUrl = domain + '/' + 相对路径（如 /202609/xxx.csv）
     */
    private String domain = "https://file.example.com";
}
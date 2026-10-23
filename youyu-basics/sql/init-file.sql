-- =====================================================
-- 文件表初始化脚本（youyu-basics file 服务）
-- 执行顺序：随 basics 服务所在库执行（公共库）。
-- =====================================================
CREATE TABLE IF NOT EXISTS `yy_file` (
    `id`           BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
    `file_id`      VARCHAR(64)   NOT NULL COMMENT '文件ID（业务侧）',
    `file_name`    VARCHAR(255)  DEFAULT NULL COMMENT '文件名',
    `file_size`    BIGINT        DEFAULT NULL COMMENT '文件大小（字节）',
    `content_type` VARCHAR(128)  DEFAULT NULL COMMENT 'MIME 类型',
    `storage_path` VARCHAR(512)  DEFAULT NULL COMMENT '存储相对路径（如 202609/uuid.csv）',
    `access_url`   VARCHAR(512)  DEFAULT NULL COMMENT '外网访问 URL（domain + 相对路径）',
    `create_time`   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by`   BIGINT        DEFAULT NULL COMMENT '创建人',
    `update_by`   BIGINT        DEFAULT NULL COMMENT '更新人',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_file_id` (`file_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='文件表';

-- =====================================================
-- 下载中心记录表（youyu-basics file 服务）
-- 说明：下载中心管理"被生成的文件 + 归属/进度/来源(type/subType)"，归属 basics 文件服务。
--      不落库下载地址：file_id 关联 file 表，访问 URL 由下载中心凭 fileId 实时换取，
--      域名变更/存储迁移只改文件服务一处配置。
-- =====================================================
CREATE TABLE IF NOT EXISTS `yy_download_record` (
    `id`            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `user_id`       BIGINT       DEFAULT NULL COMMENT '用户ID',
    `filename`      VARCHAR(255) NOT NULL COMMENT '导出文件名（含扩展名）',
    `status`        VARCHAR(32)  NOT NULL DEFAULT 'GENERATING' COMMENT '状态：GENERATING-生成中 / SUCCESS-成功 / FAIL-失败',
    `size`          BIGINT       DEFAULT NULL COMMENT '文件大小（字节）',
    `fail_reason`   VARCHAR(512) DEFAULT NULL COMMENT '失败原因',
    `type`          VARCHAR(64)  DEFAULT NULL COMMENT '主类型（领域）：如 user / order / product',
    `sub_type`      VARCHAR(64)  DEFAULT NULL COMMENT '次类型（可空）：如 user_export / user_import',
    `remark`        VARCHAR(512) DEFAULT NULL COMMENT '备注（可空）',
    `file_id`       VARCHAR(64)  DEFAULT NULL COMMENT '关联文件ID（file 表，SUCCESS 必有）',
    `create_time`    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by`   BIGINT        DEFAULT NULL COMMENT '创建人',
    `update_by`   BIGINT        DEFAULT NULL COMMENT '更新人',
    `finish_time`   DATETIME     DEFAULT NULL COMMENT '完成时间',
    PRIMARY KEY (`id`),
    KEY `idx_user_id` (`user_id`),
    KEY `idx_status` (`status`),
    KEY `idx_type` (`type`),
    KEY `idx_sub_type` (`sub_type`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='下载中心记录';

SET NAMES utf8mb4;

-- =====================================================
-- 文件表初始化脚本（youyu-basics file 服务）
-- 执行顺序：随 basics 服务所在库执行（公共库）。
-- 项目未上线，无存量数据：表结构变更直接 DROP DATABASE 重建，不写迁移脚本。
-- =====================================================
CREATE TABLE IF NOT EXISTS `yy_file` (
    `id`            BIGINT       NOT NULL COMMENT '文件ID（雪花算法生成，同时作为业务侧 fileId）',
    `file_name`     VARCHAR(255) DEFAULT NULL COMMENT '文件名',
    `file_size`     BIGINT       DEFAULT NULL COMMENT '文件大小（字节，以存储侧实测为准）',
    `content_type`  VARCHAR(128) DEFAULT NULL COMMENT 'MIME 类型（由扩展名白名单映射，不接受客户端传入）',
    `storage_path`  VARCHAR(512) DEFAULT NULL COMMENT '存储相对路径（如 avatar/1/202611/1234567890123456789.png）',
    `owner_user_id` BIGINT       DEFAULT NULL COMMENT '归属用户（上传者；导出产物为空）',
    `merchant_id`   BIGINT       DEFAULT NULL COMMENT '商户ID（可空：平台级/导出产物无商户）',
    `business_type` VARCHAR(64)  DEFAULT NULL COMMENT '业务类型（avatar / product / export ...）',
    `store_type`    VARCHAR(32)  NOT NULL DEFAULT 'local' COMMENT '存储类型：local / s3',
    `state`         VARCHAR(16)  NOT NULL DEFAULT 'PUBLISHED' COMMENT '状态：PENDING-待确认 / PUBLISHED-已发布',
    `expire_at`     BIGINT       DEFAULT NULL COMMENT 'PENDING 状态的过期时间戳（秒）；PUBLISHED 后置空',
    `create_time`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by`     BIGINT       DEFAULT NULL COMMENT '创建人',
    `update_by`     BIGINT       DEFAULT NULL COMMENT '更新人',
    `delete_time`   BIGINT       NOT NULL DEFAULT 0 COMMENT '逻辑删除时间戳（秒），0=未删除',
    PRIMARY KEY (`id`),
    KEY `idx_owner_state_expire` (`owner_user_id`, `state`, `expire_at`) COMMENT '配额统计与我的文件列表',
    KEY `idx_state_expire` (`state`, `expire_at`) COMMENT '定时清理扫描 PENDING 超期记录',
    KEY `idx_merchant_id` (`merchant_id`),
    KEY `idx_delete_time` (`delete_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='文件表（PUBLISHED 后内容不可变；删除只解除引用）';

-- =====================================================
-- 下载中心记录表（youyu-basics file 服务）
-- 说明：下载中心管理"被生成的文件 + 归属/进度/来源(type/subType)"，归属 basics 文件服务。
--      不落库下载地址：file_id 关联 file 表，访问 URL 在查询时由 file 服务实时生成，
--      域名变更/存储迁移只改文件服务一处配置。
--      file_id 存的是文件表雪花主键的字符串形式（跨服务/跨端统一用字符串，避免 JS 精度问题）。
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
    `file_id`       VARCHAR(64)  DEFAULT NULL COMMENT '关联文件ID（file 表主键的字符串形式，SUCCESS 必有）',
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

-- =====================================================
-- 文件短链表（youyu-basics file 服务）
-- 用途：对外给出「长期可用」的稳定链接（/f/{code}），点开时才 302 到短期签名地址。
--      解决的对象存储/本地存储都有硬上限的问题：S3 presigned 最长 7 天，本地令牌也不宜长期。
--      code 全局唯一（随机 Base62，10 位），撤销即逻辑删除，可随时下线。
-- =====================================================
CREATE TABLE IF NOT EXISTS `yy_file_short_link` (
    `id`               BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `code`             VARCHAR(16)  NOT NULL COMMENT '短码（Base62 随机串，默认 10 位）',
    `file_id`          BIGINT       NOT NULL COMMENT '关联文件ID（yy_file.id）',
    `owner_user_id`    BIGINT       DEFAULT NULL COMMENT '创建者（撤销鉴权用；导出产物为空）',
    `expire_at`        BIGINT       DEFAULT NULL COMMENT '短链失效时间戳（秒）；NULL=永久，靠撤销下线',
    `access_count`     BIGINT       NOT NULL DEFAULT 0 COMMENT '累计跳转次数',
    `last_access_time` DATETIME     DEFAULT NULL COMMENT '最后跳转时间',
    `remark`           VARCHAR(255) DEFAULT NULL COMMENT '备注（用途说明，便于运维定位）',
    `create_time`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by`        BIGINT       DEFAULT NULL COMMENT '创建人',
    `update_by`        BIGINT       DEFAULT NULL COMMENT '更新人',
    `delete_time`      BIGINT       NOT NULL DEFAULT 0 COMMENT '逻辑删除时间戳（秒），0=未删除（撤销即置此列）',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_code` (`code`) COMMENT '短码全局唯一：撤销后不重用，随机码无复用需求',
    KEY `idx_file_id` (`file_id`),
    KEY `idx_owner_user_id` (`owner_user_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='文件短链（长期稳定链接，跳转到短期签名地址）';

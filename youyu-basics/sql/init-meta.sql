-- =====================================================
-- 通用配置（meta）初始化脚本（youyu-basics meta 域）
-- 执行顺序：随 basics 服务所在库执行（公共库）。
-- 说明：
--   1. 配置类型由代码侧 MetaType 白名单封闭，后台只能改 name/value/status，不能新增类型；
--   2. domain 是多服务共用一张表时的分区值，各领域只读写自己的 domain；
--   3. merchant_id 只有三种含义：-1=平台默认（跨商户兜底）、0=平台自营这个商户、>0=入驻商户；
--      「默认」永远是 -1，0 绝不充当别人的兜底（它是直营商户自己的配置）；
--   4. 读取优先级：自己的行存在即终态（status=0 表示显式关闭，不回落），不存在才吃 -1 的默认值；
--   5. meta_value 存 JSON 文本，写入前由服务端校验能否按 MetaType 的目标类型反序列化。
-- =====================================================

CREATE TABLE IF NOT EXISTS `yy_meta` (
    `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `domain`      VARCHAR(64)  NOT NULL COMMENT '所属领域（共享表分区）',
    `merchant_id` BIGINT       NOT NULL DEFAULT 0 COMMENT '商户ID（-1=平台默认，0=平台自营，>0=入驻商户）',
    `meta_type`   TINYINT      NOT NULL COMMENT '配置类型（MetaType.value）',
    `name`        VARCHAR(128) NOT NULL COMMENT '配置名称（展示用）',
    `meta_value`  LONGTEXT     NOT NULL COMMENT '配置值（JSON）',
    `status`      TINYINT      NOT NULL DEFAULT 1 COMMENT '状态：0-禁用 1-启用',
    `create_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by`   BIGINT       DEFAULT NULL COMMENT '创建人',
    `update_by`   BIGINT       DEFAULT NULL COMMENT '更新人',
    `delete_time` BIGINT       NOT NULL DEFAULT 0 COMMENT '逻辑删除时间戳（秒），0=未删除',
    -- 有效行=1，删除行=NULL；MySQL 唯一索引允许多个 NULL，因此只约束有效行，不依赖秒级 delete_time
    `active_key`  TINYINT GENERATED ALWAYS AS (IF(`delete_time` = 0, 1, NULL)) STORED COMMENT '有效行标记（仅用于唯一约束）',
    PRIMARY KEY (`id`),
    -- 同领域、同商户、同类型只允许一条有效记录；删除后可重建
    UNIQUE KEY `uk_domain_merchant_type_active` (`domain`, `merchant_id`, `meta_type`, `active_key`),
    KEY `idx_domain_type` (`domain`, `meta_type`),
    KEY `idx_domain_merchant_status` (`domain`, `merchant_id`, `status`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '通用配置表（meta）';

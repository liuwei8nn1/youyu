SET NAMES utf8mb4;

-- =====================================================
-- 消息域初始化脚本（youyu-basics message 域）
-- 执行顺序：随 basics 服务所在库执行（公共库）。
-- 说明：公告 + 站内信共用一张主表（message_kind 区分），
--       已读采用「读时懒写」，不随发送 fan-out。
-- =====================================================

-- 消息主表（公告 + 站内信）
CREATE TABLE IF NOT EXISTS `yy_message` (
    `id`                 BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
    `message_kind`       TINYINT       NOT NULL COMMENT '消息类型：1-公告 2-站内信',
    `category`           TINYINT       NOT NULL COMMENT '业务分类：1-业务通知 2-系统通知 3-安全提醒 4-活动营销 9-其他',
    `source_type`        TINYINT       NOT NULL DEFAULT 1 COMMENT '来源：1-运营发送 2-系统产生',
    `title`              VARCHAR(128)  NOT NULL COMMENT '标题',
    `content`            TEXT          NOT NULL COMMENT '正文（纯文本）',
    `target_user_type`   TINYINT       NOT NULL COMMENT '目标用户类型：1-顾客 2-员工',
    `sender_merchant_id` BIGINT        NOT NULL COMMENT '发送方商户ID（0=平台）',
    `sender_id`          BIGINT        DEFAULT NULL COMMENT '发送人身份ID（yy_user_identity.id）',
    `sender_name`        VARCHAR(64)   DEFAULT NULL COMMENT '发送人名称快照',
    `audience_type`      TINYINT       NOT NULL DEFAULT 1 COMMENT '受众类型：1-全体 2-指定角色 3-指定商户 4-指定人员 5-本店关注者',
    `audience_value`     TEXT          COMMENT '受众取值（JSON 数组：角色ID/商户ID；role_code 只在商户内唯一，按编码会跨店命中）',
    `action_type`        TINYINT       NOT NULL DEFAULT 1 COMMENT '打开动作：1-仅查看 2-跳转 3-需确认',
    `link_url`           VARCHAR(512)  DEFAULT NULL COMMENT '跳转地址（action_type=2）',
    `biz_type`           VARCHAR(32)   DEFAULT NULL COMMENT '业务类型 code（发送方定义，如 ORDER/COUPON）',
    `biz_id`             VARCHAR(64)   DEFAULT NULL COMMENT '业务单据ID',
    `idempotent_key`     VARCHAR(64)   DEFAULT NULL COMMENT '幂等键（发送方提供）',
    `status`             TINYINT       NOT NULL DEFAULT 0 COMMENT '状态：0-草稿 1-已发布 2-已撤回',
    `pinned`             TINYINT       NOT NULL DEFAULT 0 COMMENT '是否置顶：1-置顶 0-不置顶',
    `publish_time`       DATETIME      DEFAULT NULL COMMENT '发布时间',
    `expire_time`        DATETIME      DEFAULT NULL COMMENT '失效时间（过期后不可见，空为永久）',
    `revoke_time`        DATETIME      DEFAULT NULL COMMENT '撤回时间',
    `create_time`        DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`        DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by`          BIGINT        DEFAULT NULL COMMENT '创建人身份ID',
    `update_by`          BIGINT        DEFAULT NULL COMMENT '更新人身份ID',
    PRIMARY KEY (`id`),
    -- 幂等：同键不重复建
    UNIQUE KEY `uk_idempotent` (`idempotent_key`),
    -- 用户端可见性：状态 + 目标用户类型 + 发送方可见 + 发布时间
    KEY `idx_visible` (`status`, `target_user_type`, `sender_merchant_id`, `publish_time`),
    -- 发送方视角（管理端按发送方 + 类型 + 状态 + 时间）
    KEY `idx_sender` (`sender_merchant_id`, `target_user_type`, `status`, `publish_time`),
    -- 业务关联查询
    KEY `idx_biz` (`biz_type`, `biz_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '消息表（公告 + 站内信共用）';

-- 消息指定人员名单（仅 audience_type=4）
CREATE TABLE IF NOT EXISTS `yy_message_audience` (
    `id`          BIGINT   NOT NULL AUTO_INCREMENT COMMENT '主键',
    `message_id`  BIGINT   NOT NULL COMMENT '消息ID',
    `identity_id` BIGINT   NOT NULL COMMENT '接收人身份ID（yy_user_identity.id）',
    `user_type`   TINYINT  NOT NULL COMMENT '接收人类型：1-顾客 2-员工',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by`   BIGINT   DEFAULT NULL COMMENT '创建人身份ID',
    `update_by`   BIGINT   DEFAULT NULL COMMENT '更新人身份ID',
    PRIMARY KEY (`id`),
    -- 一条消息一个接收人只出现一次
    UNIQUE KEY `uk_message_identity` (`message_id`, `identity_id`),
    -- 可见性 SQL 的 EXISTS 子查询按 identity_id 命中
    KEY `idx_identity` (`identity_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '消息指定人员名单';

-- 消息用户状态（读时懒写）
CREATE TABLE IF NOT EXISTS `yy_message_user_state` (
    `id`          BIGINT   NOT NULL AUTO_INCREMENT COMMENT '主键',
    `message_id`  BIGINT   NOT NULL COMMENT '消息ID',
    `identity_id` BIGINT   NOT NULL COMMENT '接收人身份ID（yy_user_identity.id）',
    `user_type`   TINYINT  NOT NULL COMMENT '接收人类型：1-顾客 2-员工',
    `read_time`   DATETIME DEFAULT NULL COMMENT '阅读时间（null 视为未读）',
    `deleted`     TINYINT  NOT NULL DEFAULT 0 COMMENT '用户侧软删除：1-已删除 0-未删除（预留）',
    `pinned`      TINYINT  NOT NULL DEFAULT 0 COMMENT '用户侧置顶：1-置顶 0-不置顶（预留）',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by`   BIGINT   DEFAULT NULL COMMENT '创建人身份ID（预留，对齐 BaseDO）',
    `update_by`   BIGINT   DEFAULT NULL COMMENT '更新人身份ID（预留，对齐 BaseDO）',
    PRIMARY KEY (`id`),
    -- 一个人对一条消息只记一行
    UNIQUE KEY `uk_message_identity` (`message_id`, `identity_id`),
    -- 未读数：按 identity_id 查已读消息
    KEY `idx_identity_read_time` (`identity_id`, `read_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '消息用户状态表（读时懒写）';

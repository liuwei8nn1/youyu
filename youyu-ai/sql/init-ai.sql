SET NAMES utf8mb4;

-- ========================================
-- YouYu AI Service 数据库初始化脚本
-- 表统一落在 youyu_db（AI 独立库 youyu_ai 已废弃：跨库没法 join 用户/商品/订单）
-- 不 seed 任何可用 provider：表空时服务要能启动，接口返回 AI_NOT_CONFIGURED
-- ========================================

-- AI 提供商实例（密钥密文落库，见 @EncryptedField）
CREATE TABLE IF NOT EXISTS `yy_ai_provider_config` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `provider_code` VARCHAR(64) NOT NULL COMMENT '提供商编码，如 dashscope / siliconflow',
    `display_name` VARCHAR(100) NOT NULL COMMENT '展示名',
    `base_url` VARCHAR(255) NOT NULL COMMENT 'OpenAI 兼容接口地址',
    `model` VARCHAR(100) NOT NULL COMMENT '默认模型',
    `api_key_cipher` VARCHAR(1024) NOT NULL DEFAULT '' COMMENT 'API Key 密文（明文由 @EncryptedField 影子字段承载，不落库）',
    `enabled` TINYINT NOT NULL DEFAULT 1 COMMENT '是否启用: 0-停用, 1-启用',
    `is_default` TINYINT NOT NULL DEFAULT 0 COMMENT '是否默认: 0-否, 1-是（全局最多一条启用）',
    `timeout_ms` INT NOT NULL DEFAULT 30000 COMMENT '单次调用超时（毫秒）',
    `max_retries` INT NOT NULL DEFAULT 2 COMMENT '最大重试次数',
    `input_price_per_1k` INT NOT NULL DEFAULT 0 COMMENT '输入单价（分/千 token）',
    `output_price_per_1k` INT NOT NULL DEFAULT 0 COMMENT '输出单价（分/千 token）',
    `health_status` VARCHAR(20) DEFAULT NULL COMMENT '连通性状态: OK / FAIL / UNKNOWN',
    `last_check_time` DATETIME DEFAULT NULL COMMENT '最近一次连通性测试时间',
    `config_version` BIGINT NOT NULL DEFAULT 1 COMMENT '配置版本，变更自增，驱动缓存失效',
    `remark` VARCHAR(255) DEFAULT NULL COMMENT '备注',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by` BIGINT DEFAULT NULL COMMENT '创建人',
    `update_by` BIGINT DEFAULT NULL COMMENT '更新人',
    `delete_time` BIGINT NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0-未删除, 非0-删除时间戳（秒）',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_provider_code_delete_time` (`provider_code`, `delete_time`),
    KEY `idx_enabled_default` (`enabled`, `is_default`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='AI 提供商实例配置';

-- AI 场景路由（scene → provider + 参数覆盖）
CREATE TABLE IF NOT EXISTS `yy_ai_scene_route` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `scene_code` VARCHAR(64) NOT NULL COMMENT '场景编码，如 PRODUCT_DESC / DEFAULT',
    `provider_code` VARCHAR(64) NOT NULL COMMENT '主提供商编码',
    `fallback_code` VARCHAR(64) DEFAULT NULL COMMENT '降级提供商编码，可空',
    `model_override` VARCHAR(100) DEFAULT NULL COMMENT '场景级模型覆盖，空则用 provider 默认模型',
    `temperature` DECIMAL(3,2) DEFAULT NULL COMMENT '场景级温度覆盖',
    `max_tokens` INT DEFAULT NULL COMMENT '场景级最大输出 token 覆盖',
    `daily_quota` INT DEFAULT NULL COMMENT '场景级日额度，空则继承全局',
    `config_version` BIGINT NOT NULL DEFAULT 1 COMMENT '配置版本，变更自增',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by` BIGINT DEFAULT NULL COMMENT '创建人',
    `update_by` BIGINT DEFAULT NULL COMMENT '更新人',
    `delete_time` BIGINT NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0-未删除, 非0-删除时间戳（秒）',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_scene_code_delete_time` (`scene_code`, `delete_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='AI 场景路由';

-- AI 模型配置（模型级上下文窗口与摘要压缩策略）
CREATE TABLE IF NOT EXISTS `yy_ai_model_config` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `provider_code` VARCHAR(64) NOT NULL COMMENT '所属提供商编码，对应 yy_ai_provider_config.provider_code',
    `model_code` VARCHAR(100) NOT NULL COMMENT 'API 实际模型编码，如 qwen-plus / deepseek-chat',
    `display_name` VARCHAR(100) NOT NULL COMMENT '展示名，H5 模型选择器显示',
    `enabled` TINYINT NOT NULL DEFAULT 1 COMMENT '是否启用: 0-停用, 1-启用',
    `context_window_tokens` INT NOT NULL DEFAULT 32000 COMMENT '模型上下文窗口（token）',
    `context_messages` INT NOT NULL DEFAULT 20 COMMENT '请求携带历史消息条数上限，0 表示不限制',
    `summary_enabled` TINYINT NOT NULL DEFAULT 1 COMMENT '是否启用摘要压缩: 0-否, 1-是',
    `summary_trigger_tokens` INT NOT NULL DEFAULT 1000 COMMENT '摘要触发阈值（估算 token）',
    `summary_keep_messages` INT NOT NULL DEFAULT 6 COMMENT '摘要时保留最近消息条数（按整轮对齐）',
    `summary_chars_per_token` INT NOT NULL DEFAULT 2 COMMENT '估算 token 的字符/token 比值',
    `config_version` BIGINT NOT NULL DEFAULT 1 COMMENT '配置版本，变更自增，驱动 Agent 缓存失效',
    `remark` VARCHAR(255) DEFAULT NULL COMMENT '备注',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by` BIGINT DEFAULT NULL COMMENT '创建人',
    `update_by` BIGINT DEFAULT NULL COMMENT '更新人',
    `delete_time` BIGINT NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0-未删除, 非0-删除时间戳（秒）',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_provider_model_delete_time` (`provider_code`, `model_code`, `delete_time`),
    KEY `idx_provider_enabled` (`provider_code`, `enabled`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='AI 模型配置（模型级上下文与摘要策略）';

-- AI 调用记录表（一次调用一行，记账的原始事实）
CREATE TABLE IF NOT EXISTS `yy_ai_call_record` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `request_id` VARCHAR(64) NOT NULL COMMENT '单次调用唯一标识（应用生成，用于串联日志）',
    `user_id` BIGINT NOT NULL DEFAULT 0 COMMENT '用户ID，0 = 匿名/未登录',
    `scene_code` VARCHAR(64) NOT NULL COMMENT '场景编码，如 PRODUCT_DESC / DEFAULT',
    `provider_code` VARCHAR(64) NOT NULL COMMENT '实际使用的提供商编码',
    `call_type` VARCHAR(32) NOT NULL COMMENT '调用类型: polish-润色, generate-生成, chat-会话问答',
    `model` VARCHAR(100) DEFAULT NULL COMMENT '实际使用的模型',
    `prompt_tokens` INT NOT NULL DEFAULT 0 COMMENT '输入 token（来自模型返回的 usage）',
    `completion_tokens` INT NOT NULL DEFAULT 0 COMMENT '输出 token（来自模型返回的 usage）',
    `total_tokens` INT NOT NULL DEFAULT 0 COMMENT '总 token = 输入 + 输出',
    `cost_micros` BIGINT NOT NULL DEFAULT 0 COMMENT '成本（微元，1 微元 = 1e-6 元；分/千token × token × 10）',
    `status` TINYINT NOT NULL DEFAULT 1 COMMENT '状态: 0-失败, 1-成功, 2-运行中(流式未结算), 3-部分(流式中断)',
    `error_code` VARCHAR(100) DEFAULT NULL COMMENT '失败时的错误码或异常类型',
    `processing_time_ms` BIGINT NOT NULL DEFAULT 0 COMMENT '处理耗时（毫秒）',
    `request_content` TEXT COMMENT '请求内容（默认不记录，开启 youyu.ai.call-log.content-enabled 后按长度截断）',
    `response_content` TEXT COMMENT '响应内容（同上）',
    `trace_id` VARCHAR(64) DEFAULT NULL COMMENT '链路 TraceId（取自 MDC）',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by` BIGINT DEFAULT NULL COMMENT '创建人',
    `update_by` BIGINT DEFAULT NULL COMMENT '更新人',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_request_id` (`request_id`),
    KEY `idx_user_time` (`user_id`, `create_time`),
    KEY `idx_scene_time` (`scene_code`, `create_time`),
    KEY `idx_create_time` (`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='AI 调用记录表';

-- AI 使用统计表（派生数据：由 call_record 按天重算，可随时重建）
CREATE TABLE IF NOT EXISTS `yy_ai_usage_stats` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `user_id` BIGINT NOT NULL DEFAULT 0 COMMENT '用户ID，0 = 匿名/未登录',
    `scene_code` VARCHAR(64) NOT NULL COMMENT '场景编码',
    `stat_date` DATE NOT NULL COMMENT '统计日期',
    `call_count` INT NOT NULL DEFAULT 0 COMMENT '调用次数',
    `success_count` INT NOT NULL DEFAULT 0 COMMENT '成功次数',
    `fail_count` INT NOT NULL DEFAULT 0 COMMENT '失败次数',
    `prompt_tokens` INT NOT NULL DEFAULT 0 COMMENT '输入 token 合计',
    `completion_tokens` INT NOT NULL DEFAULT 0 COMMENT '输出 token 合计',
    `total_tokens` INT NOT NULL DEFAULT 0 COMMENT 'token 合计',
    `cost_micros` BIGINT NOT NULL DEFAULT 0 COMMENT '成本合计（微元）',
    `total_processing_time_ms` BIGINT NOT NULL DEFAULT 0 COMMENT '处理耗时合计（毫秒）',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by` BIGINT DEFAULT NULL COMMENT '创建人',
    `update_by` BIGINT DEFAULT NULL COMMENT '更新人',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_scene_date` (`user_id`, `scene_code`, `stat_date`),
    KEY `idx_stat_date` (`stat_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='AI 使用统计表（派生）';

-- ========================================
-- 阶段 A：C 端会话与消息（AI-16 / AI-18 / AI-14）
-- 会话只归属用户，消息可选携带 productId；删除会话级联删消息、清理 Agent 检查点，不限制会话轮数（上下文由摘要压缩控制）
-- ========================================

-- AI 会话
CREATE TABLE IF NOT EXISTS `yy_ai_conversation` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `user_id` BIGINT NOT NULL COMMENT '归属用户ID（登录态，非客户端入参）',
    `title` VARCHAR(200) DEFAULT NULL COMMENT '会话标题（可由首条消息生成）',
    `status` TINYINT NOT NULL DEFAULT 1 COMMENT '状态: 1-正常, 0-已删除（保留软删行，消息与检查点已物理清理，仅留删除标记）',
    `turn_count` INT NOT NULL DEFAULT 0 COMMENT '轮数（已保存的完整或部分助手回答数，仅展示用，不设上限）',
    `last_message_at` DATETIME DEFAULT NULL COMMENT '最后一条消息时间（历史列表排序）',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by` BIGINT DEFAULT NULL COMMENT '创建人',
    `update_by` BIGINT DEFAULT NULL COMMENT '更新人',
    PRIMARY KEY (`id`),
    KEY `idx_user_status_updated` (`user_id`, `status`, `update_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='AI 会话';

-- AI 消息（含角色、可选商品上下文、引用来源、逐条 token）
CREATE TABLE IF NOT EXISTS `yy_ai_message` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `conversation_id` BIGINT NOT NULL COMMENT '所属会话ID',
    `user_id` BIGINT NOT NULL COMMENT '归属用户ID（冗余，便于归属校验与清理）',
    `role` VARCHAR(16) NOT NULL COMMENT '角色: user / assistant',
    `content` TEXT COMMENT '消息正文（原文；聊天记录不受调用日志正文开关影响）',
    `product_id` BIGINT DEFAULT NULL COMMENT '可选商品上下文：该条回答引用的商品',
    `sources` TEXT COMMENT '引用来源 JSON 数组（阶段 B 起由检索填充）',
    `prompt_tokens` INT NOT NULL DEFAULT 0 COMMENT '本条输入 token（模型 usage）',
    `completion_tokens` INT NOT NULL DEFAULT 0 COMMENT '本条输出 token（模型 usage）',
    `processing_time_ms` BIGINT NOT NULL DEFAULT 0 COMMENT '本条耗时（毫秒）',
    `request_id` VARCHAR(64) DEFAULT NULL COMMENT '对应的调用记录 request_id（串联账本；用户与助手消息都关联）',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by` BIGINT DEFAULT NULL COMMENT '创建人',
    `update_by` BIGINT DEFAULT NULL COMMENT '更新人',
    PRIMARY KEY (`id`),
    KEY `idx_conversation_id` (`conversation_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='AI 会话消息';

-- ========================================
-- SAA Graph 执行检查点（不可改名：Spring AI Alibaba 的 MysqlSaver 把表名硬编码成 GRAPH_THREAD / GRAPH_CHECKPOINT）
-- 用途：会话 Agent（ReactAgent）的跨轮状态，同一会话跨请求复用（重启/重开页面可恢复上下文）；
--      不是聊天历史（历史仍归 yy_ai_message，删会话时定向删除对应行）。服务端启动时也会 CREATE_IF_NOT_EXISTS 自建，
--      这里入库只是为了环境初始化不依赖首次调用。
-- thread_name 是我们的 business threadId（ai-chat/{userId}/{conversationId}），graph 内部另生成 thread_id。
-- 表名与结构遵循 SAA MysqlSaver，不套用项目表规范（无 create_time / update_time / delete_time 等）。
-- ========================================

CREATE TABLE IF NOT EXISTS `GRAPH_THREAD` (
    `thread_id` VARCHAR(36) PRIMARY KEY,
    `thread_name` VARCHAR(255),
    `is_released` BOOLEAN DEFAULT FALSE NOT NULL,
    `active_thread_name` VARCHAR(255) GENERATED ALWAYS AS (
        CASE WHEN `is_released` = FALSE THEN `thread_name` ELSE NULL END
    ) STORED
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='SAA 图执行线程';

CREATE TABLE IF NOT EXISTS `GRAPH_CHECKPOINT` (
    `checkpoint_seq` BIGINT NOT NULL AUTO_INCREMENT UNIQUE,
    `checkpoint_id` VARCHAR(36) PRIMARY KEY,
    `thread_id` VARCHAR(36) NOT NULL,
    `node_id` VARCHAR(255),
    `next_node_id` VARCHAR(255),
    `state_data` JSON NOT NULL,
    `saved_at` TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT `GRAPH_FK_THREAD`
        FOREIGN KEY (`thread_id`)
        REFERENCES `GRAPH_THREAD`(`thread_id`)
        ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='SAA 图执行检查点';

-- ============================================
-- MQ 消息补偿表
-- ============================================
-- 说明：
-- 1. 此表用于存储发送失败的 MQ 消息
-- 2. 重发由框架提供的定时任务 MqCompensationTask 扫描执行，但它**默认不装配**：
--    需显式配置 mq.compensation.schedule.enabled=true（多实例部署要有 Redis 提供 DistributedLock），
--    或自己注入 MessageCompensationService.execute() 交给 XXL-Job 等分布式调度
--    （触发方式详见 docs/框架组件/MQ消息补偿.md，不需要业务自己写任务类）
-- 3. 框架不内置任何 HTTP 运维入口：统计/明细/重置请注入 MessageCompensationAdminRepository 自己包 Controller
-- 4. 支持自定义表名（默认：mq_message_compensation）
-- 5. 每个使用 ReliableMessageProducer 的服务，都要在**自己的业务库**中建这张表
-- ============================================

-- DROP TABLE IF EXISTS `mq_message_compensation`;

CREATE TABLE IF NOT EXISTS `mq_message_compensation` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `message_id` VARCHAR(100) NOT NULL COMMENT '消息ID（业务唯一标识）',
    `topic` VARCHAR(100) NOT NULL COMMENT 'MQ Topic',
    `tag` VARCHAR(50) DEFAULT NULL COMMENT 'MQ Tag',
    `message_body` TEXT NOT NULL COMMENT '消息体（JSON字符串）',
    `retry_count` INT NOT NULL DEFAULT 0 COMMENT '重试次数',
    `max_retry_count` INT NOT NULL DEFAULT 3 COMMENT '最大重试次数',
    `status` TINYINT NOT NULL DEFAULT 0 COMMENT '状态: 0-待处理, 1-处理中, 2-成功, 3-失败(需人工介入)',
    `error_message` TEXT DEFAULT NULL COMMENT '错误信息',
    `next_retry_time` DATETIME DEFAULT NULL COMMENT '下次重试时间',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    -- 补偿扫描条件：
    --   (status = 0 AND (next_retry_time IS NULL OR next_retry_time <= now))
    --   OR (status = 1 AND update_time <= now - processing-timeout-seconds)
    -- 两个分支各用一个联合索引，可走 index merge
    KEY `idx_status_next_retry_time` (`status`, `next_retry_time`),
    KEY `idx_status_update_time` (`status`, `update_time`),
    KEY `idx_message_id` (`message_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='MQ消息补偿表';

-- --------------------------------------------
-- 【可选】防止同一条业务消息重复落补偿记录
-- --------------------------------------------
-- 注意：MQ 客户端自身重试、或异步回调线程与主线程并发时，同一 messageId 可能被插入多条；
-- 唯一索引可以拦住重复，但 tag 为 NULL 时 MySQL 认为 NULL 互不相等，唯一约束会失效。
-- 因此**只有当业务方保证 tag 非空（或不使用 tag 时传空串）**才建议启用：
-- ALTER TABLE `mq_message_compensation` ADD UNIQUE KEY `uk_message_id_topic_tag` (`message_id`, `topic`, `tag`);
--
-- 启用后，重复插入会抛 DuplicateKeyException。补偿重发本身对消费端是"至少一次"语义，
-- 是否启用请结合业务的消费端幂等能力评估，不要盲目打开。

-- --------------------------------------------
-- 【运维】重放需人工介入的记录（status = 3）
-- --------------------------------------------
-- `status = 3` 是终态（不在扫描范围内）；MQ 恢复后如需重放，注入 MessageCompensationAdminRepository 调 requeueFailed(N)
-- （或自己包的运维 Controller），也可直接执行下面的语句（先查再改，确认数量）：
-- SELECT COUNT(*) FROM `mq_message_compensation` WHERE status = 3;
-- UPDATE `mq_message_compensation` SET status = 0, retry_count = 0, next_retry_time = NOW()
--   WHERE status = 3 AND create_time >= DATE_SUB(NOW(), INTERVAL 7 DAY);

-- --------------------------------------------
-- 【清理】成功记录会持续膨胀，建议归档/清理（示例：保留 7 天）
-- --------------------------------------------
-- DELETE FROM `mq_message_compensation` WHERE status = 2 AND create_time < DATE_SUB(NOW(), INTERVAL 7 DAY);

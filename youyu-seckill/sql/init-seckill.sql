SET NAMES utf8mb4;

-- ============================================
-- Seckill Service - 秒杀模块 DDL
-- ============================================

-- 本脚本只建表、不删表：重跑会撞种子主键中断（不会清数据），要重建先 DROP DATABASE（见 docs/部署文档/部署与初始化.md 第九节）。
-- DROP TABLE IF EXISTS `yy_seckill_activity`;

CREATE TABLE IF NOT EXISTS `yy_seckill_activity` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '活动ID',
    `merchant_id` BIGINT NOT NULL DEFAULT 0 COMMENT '所属商户ID(从商品继承)',
    `product_id` BIGINT NOT NULL COMMENT '商品ID',
    `start_time` DATETIME NOT NULL COMMENT '活动开始时间',
    `end_time` DATETIME NOT NULL COMMENT '活动结束时间',
    `stock` INT NOT NULL COMMENT '秒杀库存',
    `limit_per_user` INT NOT NULL DEFAULT 1 COMMENT '每人限购数量',
    `seckill_price` DECIMAL(10,2) NOT NULL COMMENT '秒杀价格(下单金额按此价计算)',
    `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号(防两人同时编辑/补库存)',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    -- 一个商品同时只挂一个秒杀活动：按 productId 回源、预热、扣减库存都依赖这条唯一性
    UNIQUE KEY `uk_product_id` (`product_id`),
    KEY `idx_merchant_id` (`merchant_id`),
    KEY `idx_start_time` (`start_time`),
    KEY `idx_end_time` (`end_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='秒杀活动表';

-- ============================================
-- 初始化数据
-- 种子秒杀活动：绑定商品 1（星辰 X1 智能手表），用于 C 端秒杀链路演示
-- 活动时间取「当前时间前后」，重新建库时立即可抢购；库存首次读取活动时自动预热到 Redis
-- ============================================
INSERT INTO `yy_seckill_activity` (`merchant_id`, `product_id`, `start_time`, `end_time`, `stock`, `limit_per_user`, `seckill_price`)
VALUES (1, 1, DATE_SUB(NOW(), INTERVAL 1 HOUR), DATE_ADD(NOW(), INTERVAL 1 DAY), 30, 1, 999.00);

-- ============================================
-- MQ 消息补偿表
-- 注意：此表已由框架层统一管理，使用 youyu-framework/doc/mq-compensation-table.sql
-- 如果需要使用自定义表名，请在 application.yml 中配置：
--   mq:
--     compensation:
--       table-name: your_custom_table_name
-- ============================================

-- ============================================
-- 说明
-- ============================================
-- 1. seckill_price 必须落库：Redis 活动快照与「缓存未命中回源」都依赖它，缺失会让下单报「价格未配置」
-- 2. 活动创建/更新时写 stock 到 Redis（seckill:stock:{productId}）；缓存回源时缺失的库存 Key 按活动配置补建，扣减走 Lua 原子脚本
-- 3. 活动不建逻辑删除列：秒杀活动删除即物理删除，同时清 Redis 活动与库存 Key

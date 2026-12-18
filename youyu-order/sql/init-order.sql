SET NAMES utf8mb4;

-- ============================================
-- Order Service - 订单模块 DDL
-- ============================================

-- 本脚本只建表、不删表：重跑会撞种子主键中断（不会清数据），要重建先 DROP DATABASE（见 docs/部署文档/部署与初始化.md 第九节）。
-- DROP TABLE IF EXISTS `yy_order`;

CREATE TABLE IF NOT EXISTS `yy_order` (
    `id` BIGINT NOT NULL COMMENT '订单ID',
    `order_no` VARCHAR(50) NOT NULL COMMENT '订单号',
    `merchant_id` BIGINT NOT NULL COMMENT '所属商户ID(一单一商户，下单时从商品继承)',
    `user_id` BIGINT NOT NULL COMMENT '用户ID',
    `product_id` BIGINT NOT NULL COMMENT '商品ID',
    `product_name` VARCHAR(200) DEFAULT NULL COMMENT '商品名称快照(商品改名/删除后历史订单仍可还原)',
    `product_price` DECIMAL(10,2) DEFAULT NULL COMMENT '成交单价快照(普通=商品价，秒杀=秒杀价)',
    `quantity` INT NOT NULL COMMENT '购买数量',
    `amount` DECIMAL(10,2) NOT NULL COMMENT '订单金额',
    `order_type` VARCHAR(16) NOT NULL DEFAULT 'NORMAL' COMMENT '订单类型: NORMAL-普通订单, SECKILL-秒杀订单',
    `activity_id` BIGINT DEFAULT NULL COMMENT '关联秒杀活动ID(仅秒杀订单)',
    `pay_expire_time` DATETIME DEFAULT NULL COMMENT '支付截止时间(超时未支付则取消并回滚库存)',
    `status` TINYINT NOT NULL DEFAULT 0 COMMENT '订单状态: 0-待支付, 1-已支付, 2-已发货, 3-已完成, 4-已取消',
    `pay_channel` VARCHAR(20) DEFAULT NULL COMMENT '支付渠道(MOCK)',
    `pay_no` VARCHAR(64) DEFAULT NULL COMMENT '支付流水号',
    `pay_time` DATETIME DEFAULT NULL COMMENT '支付时间',
    `receiver_info` JSON DEFAULT NULL COMMENT '收货信息快照(JSON)',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by` BIGINT DEFAULT NULL COMMENT '创建人',
    `update_by` BIGINT DEFAULT NULL COMMENT '更新人',
    `delete_time` BIGINT NOT NULL DEFAULT 0 COMMENT '逻辑删除时间戳(0-未删除)',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_order_no_delete_time` (`order_no`, `delete_time`),
    KEY `idx_merchant_user` (`merchant_id`, `user_id`),
    KEY `idx_merchant_status` (`merchant_id`, `status`),
    -- 管理端列表按「商户 + 类型 + 状态」筛选，秒杀订单排查也走这条索引
    KEY `idx_merchant_type_status` (`merchant_id`, `order_type`, `status`),
    -- 按用户查最近订单（AI 上下文 / 订单列表）：userId 等值 + create_time 倒序，复合索引可直接覆盖排序
    KEY `idx_user_create_time` (`user_id`, `create_time`),
    KEY `idx_product_id` (`product_id`),
    KEY `idx_status` (`status`),
    KEY `idx_create_time` (`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='订单表';

-- ============================================
-- Seckill Service 表
-- ============================================

-- 14. 秒杀活动表（不继承基类，手动管理）

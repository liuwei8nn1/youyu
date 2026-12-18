
-- ============================================
-- Order Service - 订单模块 DDL
-- ============================================

-- 本脚本只建表、不删表：重跑会撞种子主键中断（不会清数据），要重建先 DROP DATABASE（见 docs/部署文档/部署与初始化.md 第九节）。
-- DROP TABLE IF EXISTS yy_order;

CREATE TABLE IF NOT EXISTS yy_order (
    id BIGINT NOT NULL,
    order_no VARCHAR(50) NOT NULL,
    merchant_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    product_name VARCHAR(200) DEFAULT NULL,
    product_price NUMERIC(10,2) DEFAULT NULL,
    quantity INT NOT NULL,
    amount NUMERIC(10,2) NOT NULL,
    order_type VARCHAR(16) NOT NULL DEFAULT 'NORMAL',
    activity_id BIGINT DEFAULT NULL,
    pay_expire_time TIMESTAMP DEFAULT NULL,
    status SMALLINT NOT NULL DEFAULT 0,
    pay_channel VARCHAR(20) DEFAULT NULL,
    pay_no VARCHAR(64) DEFAULT NULL,
    pay_time TIMESTAMP DEFAULT NULL,
    receiver_info JSONB DEFAULT NULL,
    create_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    update_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    create_by BIGINT DEFAULT NULL,
    update_by BIGINT DEFAULT NULL,
    delete_time BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT uk_order_no_delete_time UNIQUE (order_no, delete_time)
    -- 管理端列表按「商户 + 类型 + 状态」筛选，秒杀订单排查也走这条索引
    -- 按用户查最近订单（AI 上下文 / 订单列表）：userId 等值 + create_time 倒序，复合索引可直接覆盖排序
);

COMMENT ON TABLE yy_order IS '订单表';
CREATE INDEX idx_merchant_user ON yy_order (merchant_id, user_id);
CREATE INDEX idx_merchant_status ON yy_order (merchant_id, status);
CREATE INDEX idx_merchant_type_status ON yy_order (merchant_id, order_type, status);
CREATE INDEX idx_user_create_time ON yy_order (user_id, create_time);
CREATE INDEX idx_order_product_id ON yy_order (product_id);
CREATE INDEX idx_order_status ON yy_order (status);
CREATE INDEX idx_order_create_time ON yy_order (create_time);

COMMENT ON COLUMN yy_order.id IS '订单ID';
COMMENT ON COLUMN yy_order.order_no IS '订单号';
COMMENT ON COLUMN yy_order.merchant_id IS '所属商户ID(一单一商户，下单时从商品继承)';
COMMENT ON COLUMN yy_order.user_id IS '用户ID';
COMMENT ON COLUMN yy_order.product_id IS '商品ID';
COMMENT ON COLUMN yy_order.product_name IS '商品名称快照(商品改名/删除后历史订单仍可还原)';
COMMENT ON COLUMN yy_order.product_price IS '成交单价快照(普通=商品价，秒杀=秒杀价)';
COMMENT ON COLUMN yy_order.quantity IS '购买数量';
COMMENT ON COLUMN yy_order.amount IS '订单金额';
COMMENT ON COLUMN yy_order.order_type IS '订单类型: NORMAL-普通订单, SECKILL-秒杀订单';
COMMENT ON COLUMN yy_order.activity_id IS '关联秒杀活动ID(仅秒杀订单)';
COMMENT ON COLUMN yy_order.pay_expire_time IS '支付截止时间(超时未支付则取消并回滚库存)';
COMMENT ON COLUMN yy_order.status IS '订单状态: 0-待支付, 1-已支付, 2-已发货, 3-已完成, 4-已取消';
COMMENT ON COLUMN yy_order.pay_channel IS '支付渠道(MOCK)';
COMMENT ON COLUMN yy_order.pay_no IS '支付流水号';
COMMENT ON COLUMN yy_order.pay_time IS '支付时间';
COMMENT ON COLUMN yy_order.receiver_info IS '收货信息快照(JSON)';
COMMENT ON COLUMN yy_order.create_time IS '创建时间';
COMMENT ON COLUMN yy_order.update_time IS '更新时间';
COMMENT ON COLUMN yy_order.create_by IS '创建人';
COMMENT ON COLUMN yy_order.update_by IS '更新人';
COMMENT ON COLUMN yy_order.delete_time IS '逻辑删除时间戳(0-未删除)';

-- ============================================
-- Seckill Service 表
-- ============================================

-- 14. 秒杀活动表（不继承基类，手动管理）

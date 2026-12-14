SET NAMES utf8mb4;

-- ============================================
-- User Service - 用户模块 DDL
-- ============================================

-- 本脚本只建表、不删表：重跑会在种子 INSERT 处撞主键中断，但不会清掉已有数据。
-- 要重建先 DROP DATABASE（见 docs/部署文档/部署与初始化.md 第九节）；下面的 DROP 仅作备份保留，不要打开。
-- DROP TABLE IF EXISTS `yy_user_profile`;
-- DROP TABLE IF EXISTS `yy_address`;
-- DROP TABLE IF EXISTS `yy_customer`;
-- DROP TABLE IF EXISTS `yy_employee`;
-- DROP TABLE IF EXISTS `yy_sys_post`;
-- DROP TABLE IF EXISTS `yy_sys_dept`;
-- DROP TABLE IF EXISTS `yy_merchant`;

-- 1. 商户表（平台上的入驻商家，一个商品只能属于一个商户）
CREATE TABLE IF NOT EXISTS `yy_merchant` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `merchant_name` VARCHAR(100) NOT NULL COMMENT '商户名称(店铺名)',
    `merchant_code` VARCHAR(50) NOT NULL COMMENT '商户编码(唯一)',
    `logo` VARCHAR(200) DEFAULT NULL COMMENT '店铺Logo URL',
    `banner` VARCHAR(500) DEFAULT NULL COMMENT '店铺横幅 URL',
    `description` VARCHAR(500) DEFAULT NULL COMMENT '店铺简介',
    `contact_name` VARCHAR(50) DEFAULT NULL COMMENT '联系人',
    `contact_phone` VARCHAR(20) DEFAULT NULL COMMENT '联系电话',
    `status` TINYINT NOT NULL DEFAULT 1 COMMENT '状态: 0-停业, 1-营业',
    `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号(只拦商户资料并发编辑)',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by` BIGINT DEFAULT NULL COMMENT '创建人',
    `update_by` BIGINT DEFAULT NULL COMMENT '更新人',
    `delete_time` BIGINT NOT NULL DEFAULT 0 COMMENT '逻辑删除时间戳(0-未删除)',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_merchant_code_delete_time` (`merchant_code`, `delete_time`),
    KEY `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商户表';

CREATE TABLE IF NOT EXISTS `yy_user_profile` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `identity_id` BIGINT NOT NULL COMMENT '关联 yy_user_identity.id(Auth领域主键)',
    `username` VARCHAR(50) NOT NULL COMMENT '用户名',
    `nickname` VARCHAR(50) DEFAULT NULL COMMENT '昵称',
    `avatar` VARCHAR(200) DEFAULT NULL COMMENT '头像URL',
    `email` VARCHAR(100) DEFAULT NULL COMMENT '邮箱',
    `phone` VARCHAR(64) DEFAULT NULL COMMENT '手机号(落库密文, 长度需容纳加密后信封)',
    `gender` TINYINT DEFAULT 0 COMMENT '性别: 0-未知, 1-男, 2-女',
    `birthday` DATE DEFAULT NULL COMMENT '生日',
    `signature` VARCHAR(200) DEFAULT NULL COMMENT '个性签名',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by` BIGINT DEFAULT NULL COMMENT '创建人',
    `update_by` BIGINT DEFAULT NULL COMMENT '更新人',
    `delete_time` BIGINT NOT NULL DEFAULT 0 COMMENT '逻辑删除时间戳(0-未删除)',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_identity_id` (`identity_id`),
    UNIQUE KEY `uk_username_delete_time` (`username`, `delete_time`),
    UNIQUE KEY `uk_phone_delete_time` (`phone`, `delete_time`),
    UNIQUE KEY `uk_email_delete_time` (`email`, `delete_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户资料表';

-- 8. 收货地址表
CREATE TABLE IF NOT EXISTS `yy_address` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `user_id` BIGINT NOT NULL COMMENT '关联 yy_user_identity.user_id(业务用户ID)',
    `receiver_name` VARCHAR(50) NOT NULL COMMENT '收货人姓名',
    `receiver_phone` VARCHAR(20) NOT NULL COMMENT '收货人手机号',
    `province` VARCHAR(50) NOT NULL COMMENT '省份',
    `city` VARCHAR(50) NOT NULL COMMENT '城市',
    `district` VARCHAR(50) NOT NULL COMMENT '区县',
    `detail_address` VARCHAR(200) NOT NULL COMMENT '详细地址',
    `zip_code` VARCHAR(10) DEFAULT NULL COMMENT '邮编',
    `is_default` TINYINT(1) DEFAULT 0 COMMENT '是否默认地址',
    `label` VARCHAR(20) DEFAULT NULL COMMENT '地址标签(家、公司等)',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by` BIGINT DEFAULT NULL COMMENT '创建人',
    `update_by` BIGINT DEFAULT NULL COMMENT '更新人',
    `delete_time` BIGINT NOT NULL DEFAULT 0 COMMENT '逻辑删除时间戳(0-未删除)',
    `default_owner` BIGINT GENERATED ALWAYS AS (IF(`is_default` = 1 AND `delete_time` = 0, `user_id`, NULL)) STORED COMMENT '默认地址归属（仅为唯一索引服务，非默认/已删除为 NULL）',
    PRIMARY KEY (`id`),
    KEY `idx_user_id` (`user_id`),
    UNIQUE KEY `uk_default_address_per_user` (`default_owner`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='收货地址表';

-- ============================================
-- 外部顾客表（外部顾客的扩展信息）
-- ============================================
CREATE TABLE IF NOT EXISTS `yy_customer` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `identity_id` BIGINT NOT NULL COMMENT '关联user_identity.id（Auth领域主键）',
    `username` VARCHAR(50) NOT NULL COMMENT '用户名',
    `phone` VARCHAR(20) DEFAULT NULL COMMENT '手机号',
    `email` VARCHAR(100) DEFAULT NULL COMMENT '邮箱',
    `status` TINYINT NOT NULL DEFAULT 1 COMMENT '状态: 0-禁用, 1-启用',
    `register_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '注册时间',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by` BIGINT DEFAULT NULL COMMENT '创建人',
    `update_by` BIGINT DEFAULT NULL COMMENT '更新人',
    `delete_time` BIGINT NOT NULL DEFAULT 0 COMMENT '逻辑删除时间戳',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_identity_id` (`identity_id`),
    UNIQUE KEY `uk_username_delete_time` (`username`, `delete_time`),
    KEY `idx_phone` (`phone`),
    KEY `idx_email` (`email`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='外部顾客表';

-- ============================================
-- 企业员工表（企业员工的扩展信息）
-- ============================================
CREATE TABLE IF NOT EXISTS `yy_employee` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `identity_id` BIGINT DEFAULT NULL COMMENT '关联yy_user_identity.id（Auth领域主键），创建后回填',
    `merchant_id` BIGINT NOT NULL DEFAULT 0 COMMENT '所属商户ID(0-平台)',
    `owner` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否商户主账号(拥有全部权限且不可删除)',
    `username` VARCHAR(50) NOT NULL COMMENT '用户名',
    `phone` VARCHAR(20) DEFAULT NULL COMMENT '手机号',
    `email` VARCHAR(100) DEFAULT NULL COMMENT '邮箱',
    `dept_id` BIGINT DEFAULT NULL COMMENT '部门ID',
    `post_id` BIGINT DEFAULT NULL COMMENT '岗位ID',
    `status` TINYINT NOT NULL DEFAULT 1 COMMENT '状态: 0-禁用, 1-启用',
    `hire_date` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '入职时间',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by` BIGINT DEFAULT NULL COMMENT '创建人',
    `update_by` BIGINT DEFAULT NULL COMMENT '更新人',
    `delete_time` BIGINT NOT NULL DEFAULT 0 COMMENT '逻辑删除时间戳',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_identity_id` (`identity_id`),
    UNIQUE KEY `uk_username_delete_time` (`username`, `delete_time`),
    KEY `idx_merchant_id` (`merchant_id`),
    KEY `idx_phone` (`phone`),
    KEY `idx_email` (`email`),
    KEY `idx_dept_id` (`dept_id`),
    KEY `idx_post_id` (`post_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='员工表';


-- ============================================
-- 部门表
-- ============================================
CREATE TABLE IF NOT EXISTS `yy_sys_dept` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '部门ID',
    `merchant_id` BIGINT NOT NULL DEFAULT 0 COMMENT '所属商户ID(0=平台部门)',
    `parent_id` BIGINT NOT NULL DEFAULT 0 COMMENT '父部门ID',
    `dept_name` VARCHAR(100) NOT NULL COMMENT '部门名称',
    `dept_code` VARCHAR(50) NOT NULL COMMENT '部门编码(同商户内唯一，必填)',
    `leader` VARCHAR(50) DEFAULT NULL COMMENT '负责人',
    `phone` VARCHAR(20) DEFAULT NULL COMMENT '联系电话',
    `email` VARCHAR(100) DEFAULT NULL COMMENT '邮箱',
    `sort_order` INT NOT NULL DEFAULT 0 COMMENT '排序号',
    `status` TINYINT NOT NULL DEFAULT 1 COMMENT '状态: 0-禁用, 1-启用',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by` BIGINT DEFAULT NULL COMMENT '创建人',
    `update_by` BIGINT DEFAULT NULL COMMENT '更新人',
    `delete_time` BIGINT NOT NULL DEFAULT 0 COMMENT '逻辑删除时间戳',
    PRIMARY KEY (`id`),
    KEY `idx_merchant_parent` (`merchant_id`, `parent_id`),
    UNIQUE KEY `uk_merchant_dept_code_delete_time` (`merchant_id`, `dept_code`, `delete_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='部门表';

-- ============================================
-- 岗位表（平台岗位与商户岗位同表，用 merchant_id 区分）
-- ============================================
CREATE TABLE IF NOT EXISTS `yy_sys_post` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '岗位ID',
    `merchant_id` BIGINT NOT NULL DEFAULT 0 COMMENT '所属商户ID(0=平台岗位)',
    `post_code` VARCHAR(50) NOT NULL COMMENT '岗位编码',
    `post_name` VARCHAR(100) NOT NULL COMMENT '岗位名称',
    `sort_order` INT NOT NULL DEFAULT 0 COMMENT '排序号',
    `status` TINYINT NOT NULL DEFAULT 1 COMMENT '状态: 0-禁用, 1-启用',
    `remark` VARCHAR(500) DEFAULT NULL COMMENT '备注',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by` BIGINT DEFAULT NULL COMMENT '创建人',
    `update_by` BIGINT DEFAULT NULL COMMENT '更新人',
    `delete_time` BIGINT NOT NULL DEFAULT 0 COMMENT '逻辑删除时间戳',
    PRIMARY KEY (`id`),
    KEY `idx_merchant_post` (`merchant_id`, `post_code`),
    UNIQUE KEY `uk_merchant_post_code_delete_time` (`merchant_id`, `post_code`, `delete_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='岗位表';

-- 初始化平台根部门（merchant_id=0 表示平台部门）
INSERT INTO `yy_sys_dept` (`id`, `merchant_id`, `parent_id`, `dept_name`, `dept_code`, `sort_order`, `status`)
VALUES (1, 0, 0, '平台运营中心', 'PLATFORM_ROOT', 1, 1);

-- 平台子部门
INSERT INTO `yy_sys_dept` (`id`, `merchant_id`, `parent_id`, `dept_name`, `dept_code`, `sort_order`, `status`)
VALUES
(5, 0, 1, '平台研发中心', 'PLATFORM_RD', 1, 1),
(6, 0, 1, '平台运营部', 'PLATFORM_OPS', 2, 1);

-- ============================================
-- 初始化商户（平台是 0 号特殊商户）
-- ============================================
-- id=0 必须配合 NO_AUTO_VALUE_ON_ZERO，否则 MySQL 会把 0 当成「自动生成」而写入 1
SET @OLD_SQL_MODE = @@SQL_MODE;
SET SQL_MODE = 'NO_AUTO_VALUE_ON_ZERO';
INSERT INTO `yy_merchant` (`id`, `merchant_name`, `merchant_code`, `description`, `status`) VALUES
(0, '平台', 'PLATFORM', '平台自有组织架构，非入驻商户', 1);
SET SQL_MODE = @OLD_SQL_MODE;

INSERT INTO `yy_merchant` (`id`, `merchant_name`, `merchant_code`, `description`, `contact_name`, `contact_phone`, `status`) VALUES
(1, '星辰数码旗舰店', 'XINGCHEN', '主营数码电子产品', '张三', '13800000010', 1),
(2, '优品生活馆', 'YOUTPIN', '主营家居生活好物', '李四', '13800000020', 1);

-- 初始化岗位（merchant_id=0 为平台岗位，非 0 为商户岗位）
INSERT INTO `yy_sys_post` (`id`, `merchant_id`, `post_code`, `post_name`, `sort_order`, `status`, `remark`) VALUES
(1, 0, 'PLATFORM_ADMIN', '平台管理员', 1, 1, '平台最高权限岗位'),
(2, 0, 'PLATFORM_OPS', '平台运营', 2, 1, NULL),
(3, 0, 'PLATFORM_DEV', '研发工程师', 3, 1, NULL),
(4, 1, 'STORE_MANAGER', '店长', 1, 1, NULL),
(5, 1, 'CUSTOMER_SERVICE', '客服专员', 2, 1, NULL),
(6, 2, 'STORE_MANAGER', '店长', 1, 1, NULL),
(7, 1, 'MERCHANT_ADMIN', '商户管理员', 3, 1, NULL);

-- 商户 1 的部门
INSERT INTO `yy_sys_dept` (`id`, `merchant_id`, `parent_id`, `dept_name`, `dept_code`, `sort_order`, `status`) VALUES
(2, 1, 0, '星辰数码', 'XC_ROOT', 1, 1),
(3, 1, 2, '客服部', 'XC_CS', 2, 1);

-- 商户 2 的部门
INSERT INTO `yy_sys_dept` (`id`, `merchant_id`, `parent_id`, `dept_name`, `dept_code`, `sort_order`, `status`) VALUES
(4, 2, 0, '优品生活', 'YP_ROOT', 1, 1);

-- ============================================
-- 初始化测试数据（与 init-auth.sql 中的 yy_user_identity 对应）
-- 约束：yy_employee.id = yy_user_identity.user_id（员工业务主键即员工身份的 userId）
-- 新增员工时后端先落员工拿自增主键，再用它创建身份；种子数据必须遵守同样的对应关系，
-- 否则 userId 与前人重叠，查角色时会串到别人的数据。
-- ============================================

-- 平台员工 (identity_id=1, user_id=1, merchant_id=0, post_id=1 平台管理员)
INSERT INTO `yy_employee` (`id`, `identity_id`, `merchant_id`, `owner`, `username`, `phone`, `email`, `dept_id`, `post_id`, `status`) VALUES
(1, 1, 0, 0, 'platform_admin', '13800000001', 'admin@platform.com', 1, 1, 1);

-- 商户 1 主账号 (identity_id=2, user_id=2, merchant_id=1, owner=1, post_id=4 店长)
INSERT INTO `yy_employee` (`id`, `identity_id`, `merchant_id`, `owner`, `username`, `phone`, `email`, `dept_id`, `post_id`, `status`) VALUES
(2, 2, 1, 1, 'merchant_owner', '13800000002', 'owner@xingchen.com', 2, 4, 1);

-- 商户 2 主账号 (identity_id=4, user_id=4, merchant_id=2, owner=1, post_id=6 店长)
INSERT INTO `yy_employee` (`id`, `identity_id`, `merchant_id`, `owner`, `username`, `phone`, `email`, `dept_id`, `post_id`, `status`) VALUES
(4, 4, 2, 1, 'youpin_owner', '13800000004', 'owner@youpin.com', 4, 6, 1);

-- 平台运营 (identity_id=5, user_id=5, merchant_id=0, post_id=2 平台运营)
INSERT INTO `yy_employee` (`id`, `identity_id`, `merchant_id`, `owner`, `username`, `phone`, `email`, `dept_id`, `post_id`, `status`) VALUES
(5, 5, 0, 0, 'platform_operator', '13800000005', 'operator@platform.com', 6, 2, 1);

-- 平台研发 (identity_id=6, user_id=6, merchant_id=0, post_id=3 研发工程师)
INSERT INTO `yy_employee` (`id`, `identity_id`, `merchant_id`, `owner`, `username`, `phone`, `email`, `dept_id`, `post_id`, `status`) VALUES
(6, 6, 0, 0, 'platform_dev', '13800000006', 'dev@platform.com', 5, 3, 1);

-- 商户1管理员 (identity_id=7, user_id=7, merchant_id=1, post_id=7 商户管理员)
INSERT INTO `yy_employee` (`id`, `identity_id`, `merchant_id`, `owner`, `username`, `phone`, `email`, `dept_id`, `post_id`, `status`) VALUES
(7, 7, 1, 0, 'merchant_admin', '13800000007', 'admin@xingchen.com', 2, 7, 1);

-- 商户1客服 (identity_id=8, user_id=8, merchant_id=1, post_id=5 客服专员)
INSERT INTO `yy_employee` (`id`, `identity_id`, `merchant_id`, `owner`, `username`, `phone`, `email`, `dept_id`, `post_id`, `status`) VALUES
(8, 8, 1, 0, 'merchant_staff', '13800000008', 'staff@xingchen.com', 3, 5, 1);

-- 外部顾客扩展信息 (identity_id=3, user_id=3)
INSERT INTO `yy_customer` (`id`, `identity_id`, `username`, `phone`, `email`, `status`) VALUES
(1, 3, 'customer01', '13800000003', 'customer01@example.com', 1);

-- 用户资料（通用资料表）
INSERT INTO `yy_user_profile` (`id`, `identity_id`, `username`, `nickname`, `avatar`, `email`, `phone`, `gender`) VALUES
(1, 1, 'platform_admin', '平台管理员', NULL, 'admin@platform.com', '13800000001', 0),
(2, 2, 'merchant_owner', '星辰数码店长', NULL, 'owner@xingchen.com', '13800000002', 0),
(3, 3, 'customer01', '顾客01', NULL, 'customer01@example.com', '13800000003', 0),
(4, 4, 'youpin_owner', '优品店长', NULL, 'owner@youpin.com', '13800000004', 0),
(5, 5, 'platform_operator', '平台运营', NULL, 'operator@platform.com', '13800000005', 0),
(6, 6, 'platform_dev', '平台研发', NULL, 'dev@platform.com', '13800000006', 0),
(7, 7, 'merchant_admin', '星辰数码管理员', NULL, 'admin@xingchen.com', '13800000007', 0),
(8, 8, 'merchant_staff', '星辰数码客服', NULL, 'staff@xingchen.com', '13800000008', 0);

-- 顾客默认收货地址
-- 秒杀/普通下单都会读默认地址（order → user 的 /internal/user/defaultAddress），
-- 没有这条数据，MQ 消费建单会卡在「未找到默认收货地址」，秒杀链路看起来像丢单
INSERT INTO `yy_address` (`id`, `user_id`, `receiver_name`, `receiver_phone`, `province`, `city`, `district`, `detail_address`, `zip_code`, `is_default`, `label`) VALUES
(1, 3, '顾客01', '13800000003', '浙江省', '杭州市', '西湖区', '文一西路 100 号 1 幢 101 室', '310012', 1, '家');

-- ============================================
-- MQ 消息补偿表（发送失败兜底，由框架 MqCompensationTask 扫描重发）
-- 与 youyu-framework/sql/mq-compensation-table.sql 保持一致，字段变更以框架脚本为准
-- ============================================
CREATE TABLE IF NOT EXISTS `yy_mq_message_compensation` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `message_id` VARCHAR(100) NOT NULL COMMENT '消息ID（业务唯一标识）',
    `service_name` VARCHAR(64) NOT NULL DEFAULT '' COMMENT '生产者服务名，多服务共用一张表时用于隔离',
    `topic` VARCHAR(100) NOT NULL COMMENT 'MQ Topic（纯 topic，不要拼 tag）',
    `tag` VARCHAR(50) DEFAULT NULL COMMENT 'MQ Tag',
    `message_key` VARCHAR(100) DEFAULT NULL COMMENT '业务Key（排查反查用，无唯一性约束，内容由业务自定义）',
    `message_body` TEXT NOT NULL COMMENT '消息体（JSON字符串）',
    `retry_count` INT NOT NULL DEFAULT 0 COMMENT '重试次数',
    `max_retry_count` INT NOT NULL DEFAULT 3 COMMENT '最大重试次数',
    `status` TINYINT NOT NULL DEFAULT 0 COMMENT '状态: 0-待处理, 1-处理中, 2-成功, 3-失败(需人工介入)',
    `record_type` TINYINT NOT NULL DEFAULT 0 COMMENT '记录类型: 0-发送失败补偿, 1-严格模式预写(事务内落表,提交后发送,成功即删)',
    `delay_millis` BIGINT NOT NULL DEFAULT 0 COMMENT '原始延时毫秒数',
    `error_message` TEXT DEFAULT NULL COMMENT '错误信息',
    `next_retry_time` DATETIME DEFAULT NULL COMMENT '下次重试时间',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_status_next_retry_time` (`status`, `next_retry_time`),
    KEY `idx_status_update_time` (`status`, `update_time`),
    KEY `idx_message_id` (`message_id`),
    KEY `idx_status_create_time` (`status`, `create_time`),
    KEY `idx_service_status_create` (`service_name`, `status`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='MQ消息补偿表';

-- ============================================
-- MQ 死信表（重试耗尽后落库，支持重放；与 youyu-framework/sql/mq-dead-letter-table.sql 保持一致）
-- ============================================
CREATE TABLE IF NOT EXISTS `yy_mq_dead_letter` (
    `id`                  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    `message_id`          VARCHAR(128)  NOT NULL COMMENT '业务消息ID',
    `service_name`        VARCHAR(64)   NOT NULL DEFAULT '' COMMENT '消费者服务名(spring.application.name)，多服务共用一张表时用于区分来源',
    `topic`               VARCHAR(128)  NOT NULL COMMENT '原始Topic',
    `tag`                 VARCHAR(128)  NULL     COMMENT '原始Tag（重放必须带上，否则按 tag 订阅的消费者收不到）',
    `message_key`         VARCHAR(128)  NULL     COMMENT '业务Key（排查反查用，无唯一性约束，内容由业务自定义）',
    `consumer_group`      VARCHAR(128)  NOT NULL COMMENT '消费者组',
    `payload`             TEXT          NOT NULL COMMENT '原始消息体',
    `headers_json`        JSON          NULL     COMMENT '原始headers(JSON格式)',
    `final_retry_count`   TINYINT       NOT NULL COMMENT '耗尽时重试次数',
    `last_error_message`  VARCHAR(2000) NULL     COMMENT '最后一次异常信息',
    `error_stack_trace`   TEXT          NULL     COMMENT '异常堆栈（截断）',
    `mq_backend`          VARCHAR(32)   NOT NULL COMMENT '来源底层',
    `dead_at`             DATETIME(3)   NOT NULL COMMENT '进入DLQ时间',
    `status`              TINYINT       NOT NULL DEFAULT 0 COMMENT '0=待处理 1=重放成功 2=重放失败 3=已忽略',
    `replayed_at`         DATETIME(3)   NULL     COMMENT '重放时间',
    `replay_by`           VARCHAR(64)   NULL     COMMENT '重放操作人',
    `create_time`         DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`         DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_service_msg_topic` (`service_name`, `message_id`, `topic`),
    KEY `idx_service_status_dead_at` (`service_name`, `status`, `dead_at`),
    KEY `idx_topic_status` (`topic`, `status`),
    KEY `idx_dead_at` (`dead_at`),
    KEY `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='MQ死信队列表';

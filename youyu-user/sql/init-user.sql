-- ============================================
-- User Service - 用户模块 DDL
-- ============================================

DROP TABLE IF EXISTS `yy_user_profile`;
DROP TABLE IF EXISTS `yy_address`;
DROP TABLE IF EXISTS `yy_customer`;
DROP TABLE IF EXISTS `yy_employee`;
DROP TABLE IF EXISTS `yy_sys_dept`;
DROP TABLE IF EXISTS `yy_merchant`;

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
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by` BIGINT DEFAULT NULL COMMENT '创建人',
    `update_by` BIGINT DEFAULT NULL COMMENT '更新人',
    `delete_time` BIGINT NULL DEFAULT NULL COMMENT '逻辑删除时间戳(NULL-未删除)',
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
    `phone` VARCHAR(20) DEFAULT NULL COMMENT '手机号',
    `gender` TINYINT DEFAULT 0 COMMENT '性别: 0-未知, 1-男, 2-女',
    `birthday` DATE DEFAULT NULL COMMENT '生日',
    `signature` VARCHAR(200) DEFAULT NULL COMMENT '个性签名',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by` BIGINT DEFAULT NULL COMMENT '创建人',
    `update_by` BIGINT DEFAULT NULL COMMENT '更新人',
    `delete_time` BIGINT NULL DEFAULT NULL COMMENT '逻辑删除时间戳(NULL-未删除)',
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
    `delete_time` BIGINT NULL DEFAULT NULL COMMENT '逻辑删除时间戳(NULL-未删除)',
    PRIMARY KEY (`id`),
    KEY `idx_user_id` (`user_id`)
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
    `delete_time` BIGINT NULL DEFAULT NULL COMMENT '逻辑删除时间戳',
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
    `identity_id` BIGINT NOT NULL COMMENT '关联user_identity.id（Auth领域主键）',
    `merchant_id` BIGINT DEFAULT NULL COMMENT '所属商户ID(NULL-平台员工)',
    `is_owner` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否商户主账号(拥有全部权限且不可删除)',
    `username` VARCHAR(50) NOT NULL COMMENT '用户名',
    `phone` VARCHAR(20) DEFAULT NULL COMMENT '手机号',
    `email` VARCHAR(100) DEFAULT NULL COMMENT '邮箱',
    `dept_id` BIGINT DEFAULT NULL COMMENT '部门ID',
    `position` VARCHAR(100) DEFAULT NULL COMMENT '职位',
    `status` TINYINT NOT NULL DEFAULT 1 COMMENT '状态: 0-禁用, 1-启用',
    `hire_date` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '入职时间',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by` BIGINT DEFAULT NULL COMMENT '创建人',
    `update_by` BIGINT DEFAULT NULL COMMENT '更新人',
    `delete_time` BIGINT NULL DEFAULT NULL COMMENT '逻辑删除时间戳',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_identity_id` (`identity_id`),
    UNIQUE KEY `uk_username_delete_time` (`username`, `delete_time`),
    KEY `idx_merchant_id` (`merchant_id`),
    KEY `idx_phone` (`phone`),
    KEY `idx_email` (`email`),
    KEY `idx_dept_id` (`dept_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='员工表';


-- ============================================
-- 部门表
-- ============================================
CREATE TABLE IF NOT EXISTS `yy_sys_dept` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '部门ID',
    `merchant_id` BIGINT DEFAULT NULL COMMENT '所属商户ID(NULL=平台部门)',
    `parent_id` BIGINT NOT NULL DEFAULT 0 COMMENT '父部门ID',
    `dept_name` VARCHAR(100) NOT NULL COMMENT '部门名称',
    `dept_code` VARCHAR(50) DEFAULT NULL COMMENT '部门编码',
    `leader` VARCHAR(50) DEFAULT NULL COMMENT '负责人',
    `phone` VARCHAR(20) DEFAULT NULL COMMENT '联系电话',
    `email` VARCHAR(100) DEFAULT NULL COMMENT '邮箱',
    `sort_order` INT NOT NULL DEFAULT 0 COMMENT '排序号',
    `status` TINYINT NOT NULL DEFAULT 1 COMMENT '状态: 0-禁用, 1-启用',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by` BIGINT DEFAULT NULL COMMENT '创建人',
    `update_by` BIGINT DEFAULT NULL COMMENT '更新人',
    `delete_time` BIGINT NULL DEFAULT NULL COMMENT '逻辑删除时间戳',
    PRIMARY KEY (`id`),
    KEY `idx_merchant_parent` (`merchant_id`, `parent_id`),
    KEY `idx_dept_code` (`dept_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='部门表';

-- 初始化平台根部门（merchant_id=NULL 表示平台部门）
INSERT INTO `yy_sys_dept` (`id`, `merchant_id`, `parent_id`, `dept_name`, `dept_code`, `sort_order`, `status`)
VALUES (1, NULL, 0, '平台运营中心', 'PLATFORM_ROOT', 1, 1);

-- ============================================
-- 初始化商户（平台上的入驻商家）
-- ============================================
INSERT INTO `yy_merchant` (`id`, `merchant_name`, `merchant_code`, `description`, `contact_name`, `contact_phone`, `status`) VALUES
(1, '星辰数码旗舰店', 'XINGCHEN', '主营数码电子产品', '张三', '13800000010', 1),
(2, '优品生活馆', 'YOUTPIN', '主营家居生活好物', '李四', '13800000020', 1);

-- 商户 1 的部门
INSERT INTO `yy_sys_dept` (`id`, `merchant_id`, `parent_id`, `dept_name`, `dept_code`, `sort_order`, `status`) VALUES
(2, 1, 0, '星辰数码', 'XC_ROOT', 1, 1),
(3, 1, 2, '客服部', 'XC_CS', 2, 1);

-- 商户 2 的部门
INSERT INTO `yy_sys_dept` (`id`, `merchant_id`, `parent_id`, `dept_name`, `dept_code`, `sort_order`, `status`) VALUES
(4, 2, 0, '优品生活', 'YP_ROOT', 1, 1);

-- ============================================
-- 初始化测试数据（与 init-auth.sql 中的 yy_user_identity 对应）
-- ============================================

-- 平台员工 (identity_id=1, user_id=1, merchant_id=NULL)
INSERT INTO `yy_employee` (`id`, `identity_id`, `merchant_id`, `is_owner`, `username`, `phone`, `email`, `dept_id`, `position`, `status`) VALUES
(1, 1, NULL, 0, 'platform_admin', '13800000001', 'admin@platform.com', 1, '平台管理员', 1);

-- 商户 1 主账号 (identity_id=2, user_id=2, merchant_id=1, is_owner=1)
INSERT INTO `yy_employee` (`id`, `identity_id`, `merchant_id`, `is_owner`, `username`, `phone`, `email`, `dept_id`, `position`, `status`) VALUES
(2, 2, 1, 1, 'merchant_owner', '13800000002', 'owner@xingchen.com', 2, '店长', 1);

-- 商户 2 主账号 (identity_id=4, user_id=4, merchant_id=2, is_owner=1)
INSERT INTO `yy_employee` (`id`, `identity_id`, `merchant_id`, `is_owner`, `username`, `phone`, `email`, `dept_id`, `position`, `status`) VALUES
(3, 4, 2, 1, 'youpin_owner', '13800000004', 'owner@youpin.com', 4, '店长', 1);

-- 外部顾客扩展信息 (identity_id=3, user_id=3)
INSERT INTO `yy_customer` (`id`, `identity_id`, `username`, `phone`, `email`, `status`) VALUES
(1, 3, 'customer01', '13800000003', 'customer01@example.com', 1);

-- 用户资料（通用资料表）
INSERT INTO `yy_user_profile` (`id`, `identity_id`, `username`, `nickname`, `avatar`, `email`, `phone`, `gender`) VALUES
(1, 1, 'platform_admin', '平台管理员', NULL, 'admin@platform.com', '13800000001', 0),
(2, 2, 'merchant_owner', '星辰数码店长', NULL, 'owner@xingchen.com', '13800000002', 0),
(3, 3, 'customer01', '顾客01', NULL, 'customer01@example.com', '13800000003', 0),
(4, 4, 'youpin_owner', '优品店长', NULL, 'owner@youpin.com', '13800000004', 0);

SET NAMES utf8mb4;

-- ============================================
-- Auth Service - 认证授权模块 DDL
-- ============================================

-- 本脚本只建表、不删表：重跑会在种子 INSERT 处撞主键中断，但不会清掉已有数据。
-- 要重建先 DROP DATABASE（见 docs/部署文档/部署与初始化.md 第九节）；下面的 DROP 仅作备份保留，不要打开。
-- DROP TABLE IF EXISTS `yy_user_identity`;
-- DROP TABLE IF EXISTS `yy_sys_role`;
-- DROP TABLE IF EXISTS `yy_sys_menu`;
-- DROP TABLE IF EXISTS `yy_sys_role_menu`;
-- DROP TABLE IF EXISTS `yy_merchant_menu`;
-- DROP TABLE IF EXISTS `yy_user_role`;
-- DROP TABLE IF EXISTS `yy_user_device`;
-- DROP TABLE IF EXISTS `yy_password_history`;
-- DROP TABLE IF EXISTS `yy_login_log`;

-- 1. 用户身份表(统一认证表,存储所有类型用户的登录凭证)
CREATE TABLE IF NOT EXISTS `yy_user_identity` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT 'ID',
    -- 业务用户ID：员工=yy_employee.id（user 服务先落库后传入），顾客=自身身份ID（插入后回填，故允许 NULL）
    `user_id` BIGINT DEFAULT NULL COMMENT '业务用户ID（员工=employeeId，顾客=身份ID自身）',
    `username` VARCHAR(50) NOT NULL COMMENT '用户名',
    `password` VARCHAR(200) NOT NULL COMMENT '密码',
    `phone` VARCHAR(20) DEFAULT NULL COMMENT '手机号',
    `user_type` TINYINT NOT NULL DEFAULT 1 COMMENT '用户类型: 1-顾客, 2-员工(平台员工与商户员工统一)',
    -- 商户归属：与 yy_employee.merchant_id 同源，建号时由 user 服务写入。
    -- 冗余到身份表是为了让「角色归属校验」在 auth 内部闭环，不必回查 user 服务。
    -- 0-平台员工，正整数-商户员工，NULL-C 端顾客
    `merchant_id` BIGINT DEFAULT NULL COMMENT '所属商户ID(0-平台, NULL-顾客)',
    `enabled` TINYINT(1) NOT NULL DEFAULT 1 COMMENT '是否启用',
    -- 管理员创建账号 / 重置密码后置 1，本人改密后清 0；标记会写进 JWT claim mustChangePwd，
    -- 由网关 PermissionFilter 统一拦截（只放行改密 / 登出 / 刷新）
    `must_change_password` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否必须先修改密码: 0-否, 1-是(首次登录/管理员重置后)',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by` BIGINT DEFAULT NULL COMMENT '创建人',
    `update_by` BIGINT DEFAULT NULL COMMENT '更新人',
    `delete_time` BIGINT NOT NULL DEFAULT 0 COMMENT '逻辑删除时间戳(0-未删除)',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_id_user_type_delete_time` (`user_id`, `user_type`, `delete_time`),
    UNIQUE KEY `uk_username_user_type_delete_time` (`username`, `user_type`, `delete_time`),
    UNIQUE KEY `uk_phone_user_type_delete_time` (`phone`, `user_type`, `delete_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户身份表(统一认证)';

-- 2. 角色表
--    merchant_id: 角色归属，0-平台、正整数-该商户。角色是租户私有数据，没有「通用角色」
--    builtin    : 系统内置（开通商户时自动创建），禁删、禁改菜单
--    data_scope : 数据权限，决定该角色能看到哪些数据（当前只落库不解析，边界由 merchant_id 强制）
CREATE TABLE IF NOT EXISTS `yy_sys_role` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '角色ID',
    `role_code` VARCHAR(50) NOT NULL COMMENT '角色编码（同商户内唯一）',
    `role_name` VARCHAR(100) NOT NULL COMMENT '角色名称',
    `description` VARCHAR(500) DEFAULT NULL COMMENT '角色描述',
    `user_type` TINYINT NOT NULL DEFAULT 2 COMMENT '适用的用户类型: 1-顾客, 2-员工',
    `merchant_id` BIGINT NOT NULL DEFAULT 0 COMMENT '所属商户ID(0-平台)',
    `builtin` TINYINT NOT NULL DEFAULT 0 COMMENT '是否系统内置: 0-否, 1-是',
    `data_scope` TINYINT NOT NULL DEFAULT 1 COMMENT '数据权限: 1-全部, 2-本部门, 3-本部门及下级, 4-仅本人, 5-指定商户',
    `status` TINYINT NOT NULL DEFAULT 1 COMMENT '状态: 0-禁用, 1-启用',
    `sort_order` INT NOT NULL DEFAULT 0 COMMENT '排序号',
    `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号（角色信息 / 菜单授权共用，任一改动都会递增）',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by` BIGINT DEFAULT NULL COMMENT '创建人',
    `update_by` BIGINT DEFAULT NULL COMMENT '更新人',
    `delete_time` BIGINT NOT NULL DEFAULT 0 COMMENT '逻辑删除时间戳(0-未删除)',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_merchant_role_code_delete_time` (`merchant_id`, `role_code`, `delete_time`),
    KEY `idx_merchant_id` (`merchant_id`),
    KEY `idx_user_type` (`user_type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='角色表';

-- 3. 菜单表（包含权限信息）
--    target_user_type 只区分 C 端(1) 与 B 端(2)
--    scope 只用于种子授权与商户可配范围的判定（1-仅平台 / 2-平台与商户）；
--    运行时可见性仍由 yy_sys_role_menu 关联关系决定
CREATE TABLE IF NOT EXISTS `yy_sys_menu` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '菜单ID',
    `parent_id` BIGINT NOT NULL DEFAULT 0 COMMENT '父菜单ID',
    `name` VARCHAR(100) NOT NULL COMMENT '菜单名称',
    `path` VARCHAR(200) DEFAULT NULL COMMENT '路由路径',
    `component` VARCHAR(200) DEFAULT NULL COMMENT '前端组件路径',
    `icon` VARCHAR(50) DEFAULT NULL COMMENT '图标',
    `permission_code` VARCHAR(100) DEFAULT NULL COMMENT '权限编码(DIRECTORY类型可为空)',
    `type` TINYINT NOT NULL DEFAULT 2 COMMENT '菜单类型: 1-目录, 2-菜单, 3-按钮',
    `target_user_type` TINYINT NOT NULL DEFAULT 2 COMMENT '目标用户类型: 1-顾客(C端), 2-员工(B端)',
    -- 归属作用域：只回答「能不能授给商户角色」，是个布尔。
    -- 1-仅平台（默认，新增菜单不能默认对商户开放）；2-平台与商户都可授。
    -- 运行时可见性仍由 yy_sys_role_menu 决定，商户侧再叠一层 yy_merchant_menu 上限。
    `scope` TINYINT NOT NULL DEFAULT 1 COMMENT '归属作用域: 1-仅平台, 2-平台与商户',
    `visible` TINYINT NOT NULL DEFAULT 1 COMMENT '是否可见: 0-隐藏, 1-显示',
    `status` TINYINT NOT NULL DEFAULT 1 COMMENT '状态: 0-禁用, 1-启用',
    `sort_order` INT NOT NULL DEFAULT 0 COMMENT '排序号',
    `redirect` VARCHAR(200) DEFAULT NULL COMMENT '重定向路径',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by` BIGINT DEFAULT NULL COMMENT '创建人',
    `update_by` BIGINT DEFAULT NULL COMMENT '更新人',
    `delete_time` BIGINT NOT NULL DEFAULT 0 COMMENT '逻辑删除时间戳(0-未删除)',
    PRIMARY KEY (`id`),
    KEY `idx_parent_id` (`parent_id`),
    KEY `idx_permission_code` (`permission_code`),
    KEY `idx_target_user_type` (`target_user_type`),
    KEY `idx_scope` (`scope`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='菜单表';

-- 4. 角色-菜单关联表
CREATE TABLE IF NOT EXISTS `yy_sys_role_menu` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `role_id` BIGINT NOT NULL COMMENT '角色ID',
    `menu_id` BIGINT NOT NULL COMMENT '菜单ID',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by` BIGINT DEFAULT NULL COMMENT '创建人',
    `update_by` BIGINT DEFAULT NULL COMMENT '更新人',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_role_menu` (`role_id`, `menu_id`),
    KEY `idx_menu_id` (`menu_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='角色-菜单关联表';

-- 5. 用户-角色关联表（DDD: 属于 Auth 领域 - 授权关系）
CREATE TABLE IF NOT EXISTS `yy_user_role` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `user_identity_id` BIGINT NOT NULL COMMENT '用户身份ID（引用 yy_user_identity.id）',
    `user_id` BIGINT NOT NULL COMMENT '用户业务ID（冗余字段，便于查询）',
    `user_type` TINYINT NOT NULL COMMENT '用户类型: 1-顾客, 2-员工',
    `role_id` BIGINT NOT NULL COMMENT '角色ID（引用 yy_sys_role.id）',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by` BIGINT DEFAULT NULL COMMENT '创建人',
    `update_by` BIGINT DEFAULT NULL COMMENT '更新人',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_role` (`user_identity_id`, `role_id`),
    KEY `idx_user_id_type` (`user_id`, `user_type`),
    KEY `idx_role_id` (`role_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户-角色关联表';

-- 6. 用户设备表
CREATE TABLE IF NOT EXISTS `yy_user_device` (
    `id` BIGINT NOT NULL PRIMARY KEY AUTO_INCREMENT COMMENT '主键ID',
    `identity_id` BIGINT NOT NULL COMMENT '用户身份ID（关联 yy_user_identity.id）',
    `user_type` TINYINT NOT NULL DEFAULT 2 COMMENT '用户类型: 1-顾客, 2-员工',
    `device_unique_id` VARCHAR(64) NOT NULL COMMENT '客户端唯一标识(前端生成，端类型已拼进前缀)',
    -- 端类型由客户端上报（只有端自己知道是 H5 / 小程序 / App，UA 判不出来）：
    -- WEB_PC / WEB_H5 / APP_IOS / APP_ANDROID / MINI_WECHAT / MINI_ALIPAY / UNKNOWN
    -- 存 code 不存序号：这类字典会持续新增，序号在库里没有含义
    `client_type` VARCHAR(32) NOT NULL DEFAULT 'UNKNOWN' COMMENT '终端类型 code(见 TerminalType)',
    -- device_name 留空是正常的：本意是给用户自己改的别名（我的 MacBook），
    -- os / browser 由服务端解析 user_agent 得到，不依赖客户端上报
    `device_name` VARCHAR(100) COMMENT '设备名称(用户自定义)',
    `os` VARCHAR(50) COMMENT '操作系统',
    `browser` VARCHAR(50) COMMENT '浏览器',
    `ip` VARCHAR(45) COMMENT '登录IP',
    `user_agent` TEXT COMMENT '原始User-Agent',
    `login_time` DATETIME NOT NULL COMMENT '本次登录时间',
    `status` TINYINT DEFAULT 1 COMMENT '1-在线 0-已登出',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by` BIGINT DEFAULT NULL COMMENT '创建人',
    `update_by` BIGINT DEFAULT NULL COMMENT '更新人',
    UNIQUE KEY `uk_identity_device` (`identity_id`, `user_type`, `device_unique_id`),
    INDEX idx_identity_id (`identity_id`),
    INDEX idx_user_type (`user_type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户设备表';

-- 7. 密码历史表（最近 N 次密码禁止复用，只存密文）
CREATE TABLE IF NOT EXISTS `yy_password_history` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `identity_id` BIGINT NOT NULL COMMENT '关联 yy_user_identity.id',
    `password` VARCHAR(200) NOT NULL COMMENT '历史密码(BCrypt密文)',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录时间',
    PRIMARY KEY (`id`),
    KEY `idx_identity_time` (`identity_id`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='密码历史表(防复用)';

-- 8. 登录日志表（只增不改，成功与失败都记）
--    写入用独立事务（REQUIRES_NEW）：登录失败会回滚外层事务，同事务写会把这条留痕一起滚掉
CREATE TABLE IF NOT EXISTS `yy_login_log` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `identity_id` BIGINT DEFAULT NULL COMMENT '用户身份ID(用户不存在时为空)',
    `user_id` BIGINT DEFAULT NULL COMMENT '业务用户ID(员工=employeeId, 顾客=身份ID)',
    `username` VARCHAR(100) DEFAULT NULL COMMENT '登录名(手机号/邮箱按脱敏记录)',
    `user_type` TINYINT DEFAULT NULL COMMENT '用户类型: 1-顾客, 2-员工',
    `login_type` VARCHAR(20) DEFAULT NULL COMMENT '登录方式: USERNAME/PHONE/EMAIL',
    `client_type` VARCHAR(32) DEFAULT NULL COMMENT '终端类型 code(见 TerminalType)，客户端上报',
    `success` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否成功: 0-失败, 1-成功',
    `fail_reason` VARCHAR(200) DEFAULT NULL COMMENT '失败原因',
    `ip` VARCHAR(64) DEFAULT NULL COMMENT '客户端IP',
    `user_agent` VARCHAR(500) DEFAULT NULL COMMENT 'User-Agent',
    `device_unique_id` VARCHAR(100) DEFAULT NULL COMMENT '设备唯一标识',
    `login_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '登录时间',
    PRIMARY KEY (`id`),
    KEY `idx_login_time` (`login_time`),
    KEY `idx_username` (`username`),
    KEY `idx_ip` (`ip`),
    KEY `idx_identity_id` (`identity_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='登录日志表';

-- 9. 商户可用菜单表（平台配置的功能上限）
--    语义：这家店「能用到哪些菜单」。商户角色只能在这个集合内勾选，
--    员工权限 = 角色菜单 ∩ 本表。
--    减功能 = 删一行，所有角色立刻生效且可随时加回来；不动商户自己配的角色。
--    平台员工（merchant_id=0）不参与本表，C 端顾客也不参与。
CREATE TABLE IF NOT EXISTS `yy_merchant_menu` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `merchant_id` BIGINT NOT NULL COMMENT '商户ID',
    `menu_id` BIGINT NOT NULL COMMENT '菜单ID（引用 yy_sys_menu.id）',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by` BIGINT DEFAULT NULL COMMENT '创建人',
    `update_by` BIGINT DEFAULT NULL COMMENT '更新人',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_merchant_menu` (`merchant_id`, `menu_id`),
    KEY `idx_menu_id` (`menu_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商户可用菜单（平台配置的功能上限）';

-- ============================================
-- 初始化数据
-- ============================================

-- 初始化角色
-- 角色按 merchant_id 归属：0=平台，正整数=该商户。没有「通用角色」，商户要复用平台模板就复制一条自己的
INSERT INTO `yy_sys_role` (`id`, `role_code`, `role_name`, `description`, `user_type`, `merchant_id`, `builtin`, `data_scope`, `status`, `sort_order`) VALUES
-- 平台角色 (merchant_id=0)
(1, 'CUSTOMER_USER', '顾客', 'C端购物用户', 1, 0, 1, 1, 1, 1),
(2, 'PLATFORM_ADMIN', '平台超管', '平台最高权限，可见全平台数据', 2, 0, 1, 1, 1, 1),
(3, 'PLATFORM_OPERATOR', '平台运营', '负责商户入驻与运营管理', 2, 0, 0, 1, 1, 2),
-- 商户1（星辰数码旗舰店）的角色：编码可以与商户2重复，唯一性按商户隔离
(4, 'MERCHANT_OWNER', '商户主账号', '商户店铺所有者，拥有全部权限，不可删除、不可改菜单', 2, 1, 1, 1, 1, 1),
(5, 'MERCHANT_ADMIN', '商户管理员', '商户内的日常管理者，默认全量商户菜单', 2, 1, 0, 1, 1, 2),
(6, 'MERCHANT_STAFF', '商户员工', '商户内的普通员工，预置商品/订单查看与发货，可按岗位调整', 2, 1, 0, 4, 1, 3),
-- 商户2（优品生活馆）的角色
(7, 'MERCHANT_OWNER', '商户主账号', '商户店铺所有者，拥有全部权限，不可删除、不可改菜单', 2, 2, 1, 1, 1, 1),
(8, 'MERCHANT_ADMIN', '商户管理员', '商户内的日常管理者，默认全量商户菜单', 2, 2, 0, 1, 1, 2),
(9, 'MERCHANT_STAFF', '商户员工', '商户内的普通员工，预置商品/订单查看与发货，可按岗位调整', 2, 2, 0, 4, 1, 3);

-- 初始化菜单（target_user_type: 1-顾客C端, 2-员工B端）
-- 平台菜单与商户菜单同属 B 端；scope 决定种子授权范围，运行时仍靠角色关联
-- icon 必须是 Element Plus 的组件名（PascalCase），前端用 <component :is="icon"> 直出
INSERT INTO `yy_sys_menu` (`id`, `parent_id`, `name`, `path`, `component`, `icon`, `permission_code`, `type`, `target_user_type`, `visible`, `sort_order`) VALUES
-- ============
-- 系统管理（B端，平台与商户共用的管理能力）
-- ============
(1, 0, '系统管理', '/system', 'Layout', 'Setting', NULL, 1, 2, 1, 1),
(2, 1, '用户管理', '/system/user', 'system/user/index', 'User', 'system:user', 2, 2, 1, 1),
(7, 1, '角色管理', '/system/role', 'system/role/index', 'UserFilled', 'system:role', 2, 2, 1, 2),
(8, 7, '查看角色', '', '', '', 'role:view', 3, 2, 1, 1),
(9, 7, '创建角色', '', '', '', 'role:create', 3, 2, 1, 2),
(10, 7, '修改角色', '', '', '', 'role:update', 3, 2, 1, 3),
(11, 7, '删除角色', '', '', '', 'role:delete', 3, 2, 1, 4),
(12, 7, '分配权限', '', '', '', 'role:assign_menu', 3, 2, 1, 5),
(13, 1, '菜单管理', '/system/menu', 'system/menu/index', 'Menu', 'system:menu', 2, 2, 1, 3),
(14, 13, '查看菜单', '', '', '', 'menu:view', 3, 2, 1, 1),
(15, 13, '创建菜单', '', '', '', 'menu:create', 3, 2, 1, 2),
(16, 13, '修改菜单', '', '', '', 'menu:update', 3, 2, 1, 3),
(17, 13, '删除菜单', '', '', '', 'menu:delete', 3, 2, 1, 4),
-- 下载中心：导出产物统一入口（异步导出完成后在这里下载），接口只要求登录，无需权限码
(108, 1, '下载中心', '/system/download', 'system/download/index', 'Download', NULL, 2, 2, 1, 4),
-- 操作日志：平台员工看全平台，商户员工只看本商户（仓储层强制 merchant_id）——
-- 审计和「谁能动系统」放在一起，商户角色也要用它看自己的操作
(114, 1, '操作日志', '/system/oper-log', 'system/operLog/index', 'Tickets', 'system:operlog', 2, 2, 1, 5),
(115, 114, '查看操作日志', '', '', '', 'operlog:view', 3, 2, 1, 1),
(116, 114, '导出操作日志', '', '', '', 'operlog:view:export', 3, 2, 1, 2),

-- ============
-- 运维监控（仅平台：登录/在线/MQ 运维）
-- 与「权限与账号」不同域，混在系统管理里会把日常该用的角色/员工菜单淹掉
-- ============
(150, 0, '运维监控', '/ops', 'Layout', 'Odometer', NULL, 1, 2, 1, 8),
(109, 150, '登录日志', '/ops/login-log', 'system/loginLog/index', 'Document', 'system:loginlog', 2, 2, 1, 1),
(110, 150, '在线用户', '/ops/online', 'system/online/index', 'Monitor', 'system:online', 2, 2, 1, 2),
(111, 109, '查看登录日志', '', '', '', 'loginlog:view', 3, 2, 1, 1),
(112, 110, '查看在线用户', '', '', '', 'online:view', 3, 2, 1, 1),
(113, 110, '强制下线', '', '', '', 'online:kick', 3, 2, 1, 2),
-- MQ 补偿：按服务下拉查看/重放，仅平台员工（补偿表没有商户维度）
(117, 150, 'MQ 补偿', '/ops/mq-compensation', 'system/mqCompensation/index', 'Refresh', 'system:mqcomp', 2, 2, 1, 3),
(118, 117, '查看补偿记录', '', '', '', 'mqcomp:view', 3, 2, 1, 1),
(119, 117, '重放补偿消息', '', '', '', 'mqcomp:retry', 3, 2, 1, 2),
-- MQ 死信：消费重试耗尽的消息，按服务下拉查看/重放，仅平台员工
(128, 150, 'MQ 死信', '/ops/mq-dead-letter', 'system/mqDeadLetter/index', 'Warning', 'system:mqdead', 2, 2, 1, 4),
(129, 128, '查看死信', '', '', '', 'mqdead:view', 3, 2, 1, 1),
(136, 128, '重放死信', '', '', '', 'mqdead:retry', 3, 2, 1, 2),
(137, 128, '删除死信', '', '', '', 'mqdead:delete', 3, 2, 1, 3),

-- ============
-- 平台运营（仅平台角色可见，商户后台不出现）
-- 只放「平台自己的东西」：商户档案、平台级配置。
-- 「看某个商户的业务数据」不放这里，见下方「商户数据」——两类页面的增长曲线完全不同，
-- 混成一个目录，半年后就变成杂物间
-- ============
(20, 0, '平台运营', '/platform', 'Layout', 'Platform', NULL, 1, 2, 1, 2),
(21, 20, '商户管理', '/platform/merchant', 'platform/merchant/index', 'Shop', 'platform:merchant', 2, 2, 1, 1),
(22, 21, '查看商户', '', '', '', 'merchant:view', 3, 2, 1, 1),
(23, 21, '创建商户', '', '', '', 'merchant:create', 3, 2, 1, 2),
(24, 21, '修改商户', '', '', '', 'merchant:update', 3, 2, 1, 3),
(25, 21, '删除商户', '', '', '', 'merchant:delete', 3, 2, 1, 4),
-- 平台配置「这家店能用哪些菜单」，是商户角色的上限；不涉及商户自己的角色配置
(127, 21, '配置功能权限', '', '', '', 'platform:merchant:menu', 3, 2, 1, 5),

-- ============
-- 商户业务域（商户角色看自己那份；平台员工看的是「平台自营 0」那份）
-- 页面不带「商户」前缀 = 数据范围永远是自己的，由租户插件保证
-- ============
(40, 0, '商品中心', '/goods', 'Layout', 'Goods', NULL, 1, 2, 1, 4),
(41, 40, '商品管理', '/goods/product', 'product/list/index', 'ShoppingBag', 'goods:product', 2, 2, 1, 1),
(42, 41, '查看商品', '', '', '', 'product:view', 3, 2, 1, 1),
(43, 41, '创建商品', '', '', '', 'product:create', 3, 2, 1, 2),
(44, 41, '修改商品', '', '', '', 'product:update', 3, 2, 1, 3),
(45, 41, '删除商品', '', '', '', 'product:delete', 3, 2, 1, 4),
(46, 40, '分类管理', '/goods/category', 'product/category/index', 'FolderOpened', 'goods:category', 2, 2, 1, 2),
(47, 46, '查看分类', '', '', '', 'category:view', 3, 2, 1, 1),
(48, 46, '创建分类', '', '', '', 'category:create', 3, 2, 1, 2),
(49, 46, '修改分类', '', '', '', 'category:update', 3, 2, 1, 3),
(50, 40, '库存流水', '/goods/stock-flow', 'goods/stockFlow/index', 'TrendCharts', 'goods:stockflow', 2, 2, 0, 3),
(51, 50, '查看流水', '', '', '', 'stockflow:view', 3, 2, 1, 1),
(60, 0, '交易中心', '/trade', 'Layout', 'ShoppingCart', NULL, 1, 2, 1, 5),
(61, 60, '订单管理', '/trade/order', 'order/list/index', 'List', 'trade:order', 2, 2, 1, 1),
(62, 61, '查看订单', '', '', '', 'order:view', 3, 2, 1, 1),
(63, 61, '发货订单', '', '', '', 'order:ship', 3, 2, 1, 2),
(64, 61, '取消订单', '', '', '', 'order:cancel', 3, 2, 1, 3),

-- ============
-- 组织架构（商户内部的部门与员工；平台员工同结构，merchant_id=0）
-- ============
(70, 0, '组织架构', '/org', 'Layout', 'OfficeBuilding', NULL, 1, 2, 1, 7),
(71, 70, '部门管理', '/org/dept', 'enterprise/dept/index', 'Grid', 'org:dept', 2, 2, 1, 1),
(72, 71, '查看部门', '', '', '', 'dept:view', 3, 2, 1, 1),
(73, 71, '创建部门', '', '', '', 'dept:create', 3, 2, 1, 2),
(74, 71, '修改部门', '', '', '', 'dept:update', 3, 2, 1, 3),
(75, 71, '删除部门', '', '', '', 'dept:delete', 3, 2, 1, 4),
(76, 70, '员工管理', '/org/employee', 'enterprise/employee/index', 'Avatar', 'org:employee', 2, 2, 1, 2),
(77, 76, '查看员工', '', '', '', 'employee:view', 3, 2, 1, 1),
(78, 76, '创建员工', '', '', '', 'employee:create', 3, 2, 1, 2),
(79, 76, '修改员工', '', '', '', 'employee:update', 3, 2, 1, 3),
(80, 76, '删除员工', '', '', '', 'employee:delete', 3, 2, 1, 4),
(81, 76, '分配角色', '', '', '', 'employee:assign_role', 3, 2, 1, 5),
(82, 70, '岗位管理', '/org/post', 'enterprise/post/index', 'Postcard', 'org:post', 2, 2, 1, 3),
(83, 82, '岗位查询', '', '', '', 'post:view', 3, 2, 1, 1),
(84, 82, '岗位新增', '', '', '', 'post:create', 3, 2, 1, 2),
(85, 82, '岗位修改', '', '', '', 'post:update', 3, 2, 1, 3),
(86, 82, '岗位删除', '', '', '', 'post:delete', 3, 2, 1, 4),

-- ============
-- C 端商城（target_user_type=1）
-- ============
(90, 0, '商城', '/mall', 'Layout', 'Shop', NULL, 1, 1, 1, 1),
(91, 90, '首页', '/mall/home', 'mall/home/index', 'HomeFilled', 'mall:home', 2, 1, 1, 1),
(92, 90, '店铺主页', '/mall/shop', 'mall/shop/index', 'House', 'mall:shop', 2, 1, 1, 2),
(93, 90, '我的订单', '/mall/order', 'mall/order/index', 'List', 'mall:order', 2, 1, 1, 3),
(94, 90, '个人中心', '/mall/user', 'mall/user/index', 'User', 'mall:user', 2, 1, 1, 4),

-- ============
-- 用户管理 / 员工管理的按钮权限
-- 两个入口共用同一套前端组件、同一批接口，权限码**完全不复用**：
--   用户管理（菜单 2）  → system:user:*   （仅平台角色，能进该菜单的本来就是平台账号）
--   员工管理（菜单 76） → employee:*       （平台 + 商户）
-- 列表/导出是两个 URL，各方法独立声明；写接口共用一个 URL，
-- 靠 query 的 scene=system|org 分流（见 EmployeeController）。
-- 导出码由 @Permission(export = true) 在查询码后追加 :export 得到。
-- ============
(100, 2,  '导出用户', '', '', '', 'system:user:export',         3, 2, 1, 6),
(101, 76, '导出员工', '', '', '', 'employee:view:export',       3, 2, 1, 6),
(102, 2,  '新增用户', '', '', '', 'system:user:create',         3, 2, 1, 1),
(103, 2,  '编辑用户', '', '', '', 'system:user:update',         3, 2, 1, 2),
(104, 2,  '删除用户', '', '', '', 'system:user:delete',         3, 2, 1, 3),
(105, 2,  '重置密码', '', '', '', 'system:user:reset_password', 3, 2, 1, 4),
(106, 2,  '分配角色', '', '', '', 'system:user:assign_role',    3, 2, 1, 5),
(107, 76, '重置密码', '', '', '', 'employee:reset_password',    3, 2, 1, 7),
-- 消息管理：公告 + 站内信（一期仅平台运营管理；商户发本店顾客后续开放入口）
(120, 1, '消息管理', '/system/message', 'system/message/index', 'Bell', 'system:message', 2, 2, 1, 9),
(121, 120, '查看消息', '', '', '', 'message:view', 3, 2, 1, 1),
(122, 120, '创建消息', '', '', '', 'message:create', 3, 2, 1, 2),
(123, 120, '修改消息', '', '', '', 'message:update', 3, 2, 1, 3),
(124, 120, '发布消息', '', '', '', 'message:publish', 3, 2, 1, 4),
(125, 120, '撤回消息', '', '', '', 'message:withdraw', 3, 2, 1, 5),
(126, 120, '删除消息', '', '', '', 'message:delete', 3, 2, 1, 6),

-- ============
-- 秒杀中心（商户营销能力；活动归属从商品继承，商户只能看到/维护本店活动）
-- ============
(130, 0, '秒杀中心', '/seckill', 'Layout', 'Timer', NULL, 1, 2, 1, 6),
(131, 130, '活动管理', '/seckill/activity', 'seckill/activity/index', 'AlarmClock', 'seckill:activity', 2, 2, 1, 1),
(132, 131, '查看活动', '', '', '', 'seckill:activity:view', 3, 2, 1, 1),
(133, 131, '创建活动', '', '', '', 'seckill:activity:create', 3, 2, 1, 2),
(134, 131, '修改活动', '', '', '', 'seckill:activity:update', 3, 2, 1, 3),
(135, 131, '删除活动', '', '', '', 'seckill:activity:delete', 3, 2, 1, 4),

-- ============
-- 通用配置（商户自维护那一层：每家店自己改客服电话等）
-- 商户员工改本店、平台员工改平台自营（0）那一份；没配的项继承「平台运营 → 默认配置」的默认值
-- ============
(138, 1, '通用配置', '/system/meta', 'system/meta/index', 'Tools', 'system:meta', 2, 2, 1, 11),
(139, 138, '查看配置', '', '', '', 'meta:view', 3, 2, 1, 1),
(140, 138, '创建配置', '', '', '', 'meta:create', 3, 2, 1, 2),
(141, 138, '修改配置', '', '', '', 'meta:update', 3, 2, 1, 3),
(142, 138, '删除配置', '', '', '', 'meta:delete', 3, 2, 1, 4),
-- ============
-- 商户数据（总台数据视角）：平台查看入驻商户的业务数据（只读）
-- 与商户自己的「商品管理 / 订单管理 / 活动管理」是两套菜单：那套的边界是登录身份，
-- 这套的边界是入参里选的商户，权限码也各自独立（platform:*:view）。
-- 命名统一「商户」前缀：前缀 = 我正在看别人的数据，不带前缀的就是自己的。
-- 将来加「商户报表 / 商户售后 / 商户评价」都挂这里，不要往平台运营里塞
-- ============
(149, 0, '商户数据', '/platform-data', 'Layout', 'DataLine', NULL, 1, 2, 1, 3),
(143, 149, '商户商品', '/platform-data/merchant-product', 'platform/merchantProduct/index', 'ShoppingBag', 'platform:product:view', 2, 2, 1, 1),
(144, 149, '商户订单', '/platform-data/merchant-order', 'platform/merchantOrder/index', 'List', 'platform:order:view', 2, 2, 1, 2),
(145, 149, '商户秒杀', '/platform-data/merchant-seckill', 'platform/merchantSeckill/index', 'Timer', 'platform:seckill:view', 2, 2, 1, 3),
-- ============
-- 平台默认配置（scope 默认 1-仅平台）
-- 商户没自配时吃这里的值（yy_meta.merchant_id = -1）；0 是平台自营自己那份，不当别人的默认
-- ============
(146, 20, '默认配置', '/platform/meta', 'platform/meta/index', 'Tools', 'platform:meta', 2, 2, 1, 2),
(147, 146, '查看默认配置', '', '', '', 'meta:default:view', 3, 2, 1, 1),
(148, 146, '修改默认配置', '', '', '', 'meta:default:update', 3, 2, 1, 2),
-- ============
-- AI 模型配置（平台级技术配置：提供商密钥、单价、场景路由）
-- 与「默认配置」分开：那边是业务默认值（客服电话等），这边动一下会影响所有 AI 调用，
-- 只有平台运维该碰，scope 固定 1，不进商户菜单
-- ============
(160, 20, 'AI 模型配置', '/platform/ai-provider', 'platform/aiProvider/index', 'MagicStick', 'platform:ai', 2, 2, 1, 3),
(161, 160, '查看提供商', '', '', '', 'ai:provider:view', 3, 2, 1, 1),
(162, 160, '新增提供商', '', '', '', 'ai:provider:create', 3, 2, 1, 2),
(163, 160, '编辑提供商', '', '', '', 'ai:provider:update', 3, 2, 1, 3),
(164, 160, '删除提供商', '', '', '', 'ai:provider:delete', 3, 2, 1, 4),
(165, 160, '连通性测试', '', '', '', 'ai:provider:test', 3, 2, 1, 5),
(166, 160, '查看场景路由', '', '', '', 'ai:route:view', 3, 2, 1, 6),
(167, 160, '保存场景路由', '', '', '', 'ai:route:update', 3, 2, 1, 7),
(168, 160, '删除场景路由', '', '', '', 'ai:route:delete', 3, 2, 1, 8);

-- 菜单归属（scope 默认 1-仅平台）：
--   1-仅平台：平台专属功能 —— 用户/菜单管理、平台运营、商户数据、运维监控、消息管理、默认配置
--   2-平台与商户：商户业务菜单（商品/交易/秒杀/组织架构）+ 两边都要用的工具
--                （系统管理目录、角色管理、下载中心、操作日志、通用配置）
-- 没有第三档：能不能给商户用是个布尔，C 端菜单只有平台角色能授，归 1。
UPDATE `yy_sys_menu` SET `scope` = 1
WHERE `id` IN (2, 13, 14, 15, 16, 17,
               20, 21, 22, 23, 24, 25, 127,
               149, 143, 144, 145,
               146, 147, 148,
               150, 109, 110, 111, 112, 113, 117, 118, 119,
               128, 129, 136, 137,
               100, 102, 103, 104, 105, 106,
               120, 121, 122, 123, 124, 125, 126,
               160, 161, 162, 163, 164, 165, 166, 167, 168);
UPDATE `yy_sys_menu` SET `scope` = 2
WHERE `id` BETWEEN 40 AND 86 OR `id` IN (101, 107, 130, 131, 132, 133, 134, 135);
-- 系统管理目录 + 角色管理 + 下载中心 + 操作日志：商户也要用，但目录下还有平台专属子节点
-- （7-12 = 角色管理及其按钮：商户要自己建角色、配菜单；13-17 菜单管理仍平台专属）
UPDATE `yy_sys_menu` SET `scope` = 2 WHERE `id` IN (1, 7, 8, 9, 10, 11, 12, 108, 114, 115, 116,
                                                       138, 139, 140, 141, 142);
-- C 端商城菜单：只有平台角色能授（顾客角色是平台角色）
UPDATE `yy_sys_menu` SET `scope` = 1 WHERE `target_user_type` = 1;

-- 初始化角色-菜单关联关系

-- 平台超管 (role_id=2) 拥有所有 B 端菜单
INSERT INTO `yy_sys_role_menu` (`role_id`, `menu_id`)
SELECT 2, id FROM `yy_sys_menu` WHERE target_user_type = 2;

-- 平台运营 (role_id=3) 拥有除危险删除外的 B 端菜单
INSERT INTO `yy_sys_role_menu` (`role_id`, `menu_id`)
SELECT 3, id FROM `yy_sys_menu`
WHERE target_user_type = 2
  AND (permission_code IS NULL OR permission_code NOT IN (
      'role:delete', 'menu:create', 'menu:update', 'menu:delete',
      'merchant:delete', 'employee:delete', 'post:delete', 'system:user:delete', 'message:delete',
      'seckill:activity:delete', 'mqdead:delete', 'meta:delete'
  ));

-- 商户各家的 主账号 / 管理员：全部「平台与商户」档菜单
-- 按「角色归属 + 菜单 scope」关联，不再按 role_id 区间：新增商户只要建了角色就自动适用。
-- 菜单 scope 与角色归属必须匹配，这条规则在代码里也有硬校验（assignMenusToRole）。
INSERT INTO `yy_sys_role_menu` (`role_id`, `menu_id`)
SELECT r.id, m.id
FROM `yy_sys_role` r
         JOIN `yy_sys_menu` m
WHERE r.merchant_id > 0
  AND r.role_code IN ('MERCHANT_OWNER', 'MERCHANT_ADMIN')
  AND m.target_user_type = 2
  AND m.scope = 2;

-- 商户各家的 普通员工：预置「一线能用起来的最小集合」
-- 商品中心 / 商品管理 / 查看商品 + 交易中心 / 订单管理 / 查看订单 / 发货订单
-- 不给组织架构（人事）、角色管理（授权）、操作日志（审计），也不给商品与分类的增删改
-- 白名单与 RoleApplicationService.staffMenuIds 保持一致：用 path / 权限码匹配，不写死菜单 ID
INSERT INTO `yy_sys_role_menu` (`role_id`, `menu_id`)
SELECT r.id, m.id
FROM `yy_sys_role` r
         JOIN `yy_sys_menu` m
WHERE r.merchant_id > 0
  AND r.role_code = 'MERCHANT_STAFF'
  AND m.target_user_type = 2
  AND m.scope = 2
  AND (m.path IN ('/goods', '/goods/product', '/trade', '/trade/order')
       OR m.permission_code IN ('product:view', 'order:view', 'order:ship'));

-- 顾客 (role_id=1) 拥有 C 端全部菜单
INSERT INTO `yy_sys_role_menu` (`role_id`, `menu_id`)
SELECT 1, id FROM `yy_sys_menu` WHERE target_user_type = 1;

-- 商户可用菜单：两个种子商户默认拥有全部「平台与商户」档的 B 端菜单
-- 线上开通新商户时由 initializeMerchantRoles 做同样的事，走这里是种子数据的快照
INSERT INTO `yy_merchant_menu` (`merchant_id`, `menu_id`)
SELECT t.merchant_id, m.id
FROM (SELECT 1 AS merchant_id UNION ALL SELECT 2) t
         JOIN `yy_sys_menu` m
WHERE m.target_user_type = 2
  AND m.scope = 2;

-- 插入测试用户数据(密码均为BCrypt加密)
-- 原始密码: 所有账号统一使用 Admin123
-- 说明: 为了测试方便，所有账号统一使用密码 Admin123，登录后可以自行修改
-- 如需生成新密码，可使用以下Java代码:
-- import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
-- System.out.println(new BCryptPasswordEncoder().encode("your_password"));
INSERT INTO `yy_user_identity` (`id`, `user_id`, `username`, `password`, `phone`, `user_type`, `merchant_id`, `enabled`) VALUES
-- 平台员工 (user_type=2, merchant_id=0) - 密码: Admin123
(1, 1, 'platform_admin', '$2a$10$hV54g36ey1OnWfgLWXtzz.CwYBIdk.RqHN4FpVmyg.cgKGqEDuPAq', '13800000001', 2, 0, 1),
-- 商户1主账号 (user_type=2, merchant_id=1) - 密码: Admin123
(2, 2, 'merchant_owner', '$2a$10$hV54g36ey1OnWfgLWXtzz.CwYBIdk.RqHN4FpVmyg.cgKGqEDuPAq', '13800000002', 2, 1, 1),
-- 外部顾客 (user_type=1, merchant_id=NULL) - 密码: Admin123
(3, 3, 'customer01', '$2a$10$hV54g36ey1OnWfgLWXtzz.CwYBIdk.RqHN4FpVmyg.cgKGqEDuPAq', '13800000003', 1, NULL, 1),
-- 商户2主账号 (user_type=2, merchant_id=2) - 密码: Admin123
(4, 4, 'youpin_owner', '$2a$10$hV54g36ey1OnWfgLWXtzz.CwYBIdk.RqHN4FpVmyg.cgKGqEDuPAq', '13800000004', 2, 2, 1),
-- 平台运营 (user_type=2, merchant_id=0) - 密码: Admin123
(5, 5, 'platform_operator', '$2a$10$hV54g36ey1OnWfgLWXtzz.CwYBIdk.RqHN4FpVmyg.cgKGqEDuPAq', '13800000005', 2, 0, 1),
-- 平台研发 (user_type=2, merchant_id=0) - 密码: Admin123
(6, 6, 'platform_dev', '$2a$10$hV54g36ey1OnWfgLWXtzz.CwYBIdk.RqHN4FpVmyg.cgKGqEDuPAq', '13800000006', 2, 0, 1),
-- 商户1管理员 (user_type=2, merchant_id=1) - 密码: Admin123
(7, 7, 'merchant_admin', '$2a$10$hV54g36ey1OnWfgLWXtzz.CwYBIdk.RqHN4FpVmyg.cgKGqEDuPAq', '13800000007', 2, 1, 1),
-- 商户1客服 (user_type=2, merchant_id=1) - 密码: Admin123
(8, 8, 'merchant_staff', '$2a$10$hV54g36ey1OnWfgLWXtzz.CwYBIdk.RqHN4FpVmyg.cgKGqEDuPAq', '13800000008', 2, 1, 1);

-- 初始化用户-角色关联关系
-- 注意: user_identity_id 是 yy_user_identity 表的 id 字段，不是 user_id
INSERT INTO `yy_user_role` (`user_identity_id`, `user_id`, `user_type`, `role_id`) VALUES
-- platform_admin (user_identity_id=1) -> PLATFORM_ADMIN (merchant_id=0, role_id=2)
(1, 1, 2, 2),
-- merchant_owner (user_identity_id=2) -> 商户1 MERCHANT_OWNER (role_id=4)
(2, 2, 2, 4),
-- customer01 (user_identity_id=3) -> CUSTOMER_USER (role_id=1)
(3, 3, 1, 1),
-- youpin_owner (user_identity_id=4) -> 商户2 MERCHANT_OWNER (role_id=7)，每家一条，不复用
(4, 4, 2, 7),
-- platform_operator (user_identity_id=5) -> PLATFORM_OPERATOR (role_id=3)
(5, 5, 2, 3),
-- platform_dev (user_identity_id=6) -> PLATFORM_OPERATOR (role_id=3)
(6, 6, 2, 3),
-- merchant_admin (user_identity_id=7) -> 商户1 MERCHANT_ADMIN (role_id=5)
(7, 7, 2, 5),
-- merchant_staff (user_identity_id=8) -> 商户1 MERCHANT_STAFF (role_id=6)
(8, 8, 2, 6);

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

SET NAMES utf8mb4;

-- =====================================================
-- 操作日志表初始化脚本（youyu-basics operlog 域）
-- 执行顺序：随 basics 服务所在库执行（公共库）。
-- 说明：业务服务经 youyu-basics-sdk 的 OperLogPublisher 调用内部接口
--       POST /internal/oper-logs 写入，basics 落库。
-- =====================================================
CREATE TABLE IF NOT EXISTS `yy_oper_log` (
    `id`             BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
    `module`         VARCHAR(64)   DEFAULT NULL COMMENT '业务模块（user / order / product ...）',
    `operation`      VARCHAR(255)  DEFAULT NULL COMMENT '操作描述',
    `method`         VARCHAR(255)  DEFAULT NULL COMMENT '调用方法（类名.方法名）',
    `request_method` VARCHAR(16)   DEFAULT NULL COMMENT 'HTTP 方法',
    `request_uri`    VARCHAR(255)  DEFAULT NULL COMMENT '请求地址',
    `operator_id`    BIGINT        DEFAULT NULL COMMENT '操作人身份ID（yy_user_identity.id，不是 userId）',
    `operator_type`  TINYINT       DEFAULT NULL COMMENT '操作人类型：0未知 1顾客 2员工',
    `operator_name`  VARCHAR(64)   DEFAULT NULL COMMENT '操作人名称快照',
    `merchant_id`    BIGINT        DEFAULT NULL COMMENT '操作人所属商户ID（平台员工 / 顾客为空）',
    `params`         TEXT          DEFAULT NULL COMMENT '请求参数（脱敏后的序列化字符串）',
    `trace_id`       VARCHAR(64)   DEFAULT NULL COMMENT '根 TraceId',
    `ip`             VARCHAR(64)   DEFAULT NULL COMMENT '操作 IP',
    `oper_time`      DATETIME      NOT NULL COMMENT '操作发生时间（业务侧产生消息的时间，非落库时间）',
    `status`         TINYINT       NOT NULL DEFAULT 1 COMMENT '状态：1成功 0失败',
    `error_msg`      VARCHAR(1024) DEFAULT NULL COMMENT '失败信息',
    `cost_time`      BIGINT        DEFAULT NULL COMMENT '耗时（毫秒）',
    `create_time`    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '落库时间',
    `update_time`    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `create_by`      BIGINT        DEFAULT NULL COMMENT '创建人',
    `update_by`      BIGINT        DEFAULT NULL COMMENT '更新人',
    PRIMARY KEY (`id`),
    -- 管理端默认按操作时间倒序分页
    KEY `idx_oper_time` (`oper_time`),
    -- 高频组合：按模块 + 时间范围
    KEY `idx_module_oper_time` (`module`, `oper_time`),
    -- 高频组合：查某个操作人的操作记录 + 时间范围
    KEY `idx_operator_oper_time` (`operator_id`, `oper_time`),
    -- 商户员工查询由仓储强制带 merchant_id + 时间范围
    KEY `idx_merchant_oper_time` (`merchant_id`, `oper_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='操作日志表';

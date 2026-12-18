package com.youyu.basics.infrastructure.operlog.persistence.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.youyu.framework.datasource.mybatis.BaseDO;
import com.youyu.framework.datasource.mybatis.MerchantScoped;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDateTime;

/**
 * 操作日志持久化对象（审计日志）。
 * <p>
 * 领域模型见 {@code com.youyu.basics.domain.operlog.model.OperLog}：审计日志是「已经发生的事实」，
 * 没有状态流转与业务不变量，模型只做数据载体，DO ↔ 模型互转在 persistence 层完成。
 * <p>
 * 实现 {@link MerchantScoped}：查询时由
 * 租户插件强制追加 {@code merchant_id} 条件，
 * 商户员工的日志互相不可见。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("yy_oper_log")
public class OperLogDO extends BaseDO implements MerchantScoped {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 业务模块（如 user / order / product） */
    private String module;

    /** 操作描述 */
    private String operation;

    /** 调用方法（类名.方法名） */
    private String method;

    /** HTTP 方法 */
    private String requestMethod;

    /** 请求地址 */
    private String requestUri;

    /** 操作人身份ID（yy_user_identity.id） */
    private Long operatorId;

    /** 操作人类型（0未知 / 1顾客 / 2员工） */
    private Integer operatorType;

    /** 操作人名称快照 */
    private String operatorName;

    /** 操作人所属商户ID（平台员工为 0，顾客为 null） */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long merchantId;

    /** 请求参数（脱敏后的序列化字符串） */
    private String params;

    /** 根 TraceId */
    private String traceId;

    /** 操作 IP */
    private String ip;

    /** 操作发生时间（业务侧产生消息的时间，非落库时间） */
    private LocalDateTime operTime;

    /** 状态：1成功 0失败 */
    private Integer status;

    /** 失败信息 */
    private String errorMsg;

    /** 耗时（毫秒） */
    private Long costTime;

    public static final String MODULE = "module";
    public static final String OPERATION = "operation";
    public static final String METHOD = "method";
    public static final String REQUEST_METHOD = "request_method";
    public static final String REQUEST_URI = "request_uri";
    public static final String OPERATOR_ID = "operator_id";
    public static final String OPERATOR_TYPE = "operator_type";
    public static final String OPERATOR_NAME = "operator_name";
    public static final String MERCHANT_ID = "merchant_id";
    public static final String PARAMS = "params";
    public static final String TRACE_ID = "trace_id";
    public static final String IP = "ip";
    public static final String OPER_TIME = "oper_time";
    public static final String STATUS = "status";
    public static final String ERROR_MSG = "error_msg";
    public static final String COST_TIME = "cost_time";
}

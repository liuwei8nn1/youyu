package com.youyu.basics.api.operlog.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 操作日志消息（basics 操作日志契约）。
 * <p>
 * 业务服务在关键动作处显式构造本对象，经 {@code youyu-basics-sdk} 的
 * {@code OperLogPublisher} 走内部 Feign 接口写入 basics，落库 {@code yy_oper_log}。
 * <p>
 * <b>大部分字段不需要调用方填写</b>：{@code operTime} / {@code traceId} / {@code ip} /
 * {@code requestMethod} / {@code requestUri} / {@code operatorId} / {@code operatorType} /
 * {@code operatorName} / {@code merchantId} 由发布器从当前请求上下文自动补齐（显式赋值优先）。
 * <p>
 * 各字段即操作日志表的落库字段，字段名与 {@code OperLogDO} 保持一致，basics 服务端直接做属性拷贝即可。
 * <p>
 * 契约归 basics（数据的 owner），生产端只做「组装 + 发送」，
 * 因此消息体同时可用于 Feign 与 MQ 两种传输方式。
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class OperLogMessage implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 状态：操作成功 */
    public static final int STATUS_SUCCESS = 1;

    /** 状态：操作失败 */
    public static final int STATUS_FAIL = 0;

    /** 业务模块（如 user / order / product） */
    private String module;

    /** 操作描述（人话，如“新增用户”） */
    private String operation;

    /** 调用方法（类名.方法名） */
    private String method;

    /** HTTP 方法（GET / POST / ...） */
    private String requestMethod;

    /** 请求地址 */
    private String requestUri;

    /**
     * 操作人身份ID（= {@code UserInfo.sid}，即 {@code yy_user_identity.id}，auth 账户主键）。
     * <p>系统 / 定时任务等无登录主体触发时为 {@code null}。
     */
    private Long operatorId;

    /**
     * 操作人类型（= {@code UserInfo.userType}，{@code UserType} 枚举值 0未知 / 1顾客 / 2员工）。
     * <p>用于跨服务解析「操作人是谁」（微服务下无法连表，凭类型决定去哪个服务/表解析身份）。
     */
    private Integer operatorType;

    /** 操作人名称快照（写时冗余，避免管理端逐行跨服务解析身份） */
    private String operatorName;

    /** 操作人所属商户ID（平台员工为 0，顾客为 null） */
    private Long merchantId;

    /** 请求参数（序列化后的字符串，建议用 {@code OperLogParams#of(Object)} 生成） */
    private String params;

    /** 链路 TraceId（根 TraceId，便于与日志平台前缀匹配） */
    private String traceId;

    /** 操作 IP */
    private String ip;

    /**
     * 操作发生时间（业务侧产生消息的时间）。
     * <p>与落库时间（{@code create_time}）区分：审计时间必须取操作实际发生的时间。
     */
    private LocalDateTime operTime;

    /** 状态：1成功 0失败（默认成功，失败时由业务显式置 {@link #STATUS_FAIL}） */
    @Builder.Default
    private Integer status = STATUS_SUCCESS;

    /** 失败信息（status=FAIL 时） */
    private String errorMsg;

    /** 耗时（毫秒） */
    private Long costTime;
}

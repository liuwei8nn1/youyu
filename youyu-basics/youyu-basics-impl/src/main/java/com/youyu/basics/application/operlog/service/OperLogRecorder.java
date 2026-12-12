package com.youyu.basics.application.operlog.service;

import com.alibaba.fastjson2.JSON;
import com.youyu.basics.api.operlog.dto.OperLogMessage;
import com.youyu.framework.context.MerchantContextHolder;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.common.context.UserInfo;
import com.youyu.framework.context.web.util.RequestContextUtil;
import com.youyu.framework.context.web.util.TraceIdGenerator;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import jakarta.annotation.Resource;

/**
 * 本服务内的操作审计入口。
 * <p>
 * <b>为什么需要它</b>：其他服务通过 {@code basics-sdk} 的 {@code OperLogPublisher} 经 Feign 把日志
 * 写到 basics，basics 自己再 Feign 一次就是绕圈（还要多依赖一个只为"外部调用者"准备的 SDK）。
 * 这里直接调 {@link OperLogApplicationService} 落库，同时把上下文补齐逻辑收在一处，
 * 业务代码只写 {@code module / operation / params}。
 * <p>
 * <b>为什么统一从这里进</b>：审计最容易出的问题不是"没写"，而是"每处各写一遍、字段漏一半"
 * （比如忘了取 sid、忘了商户归属）。收口后新增审计点是一行调用。
 * <p>
 * <b>不阻断业务</b>：审计写入失败只记 error，不抛异常 —— 审计不能拖垮主流程。
 */
@Slf4j
@Component
public class OperLogRecorder {

    /** 文件相关的审计都归这个 module */
    public static final String MODULE_FILE = "file";

    @Resource
    private OperLogApplicationService operLogApplicationService;
    /**
     * 记录一条操作审计。
     *
     * @param module    业务模块（见 {@link #MODULE_FILE} 等常量）
     * @param operation 操作描述（人话，如"删除文件"）
     * @param params    参数（可为 null；会序列化成 JSON 并按列宽截断）
     */
    public void record(String module, String operation, Object params) {
        try {
            OperLogMessage message = OperLogMessage.builder()
                    .module(module)
                    .operation(operation)
                    .params(params == null ? null : JSON.toJSONString(params))
                    .build();
            enrich(message);
            operLogApplicationService.record(message);
        } catch (RuntimeException e) {
            log.error("[oper-log] 审计写入失败: module={}, operation={}", module, operation, e);
        }
    }

    /**
     * 从当前请求上下文补齐操作人与来源（与 basics-sdk 的 {@code OperLogPublisher} 规则一致）。
     */
    private void enrich(OperLogMessage message) {
        // 操作人取 sid（yy_user_identity.id），不是 userId —— 跨服务解析身份靠它
        UserInfo userInfo = UserContextHolder.getUserInfo();
        message.setOperatorId(userInfo.getSid());
        message.setOperatorType(userInfo.getUserType());
        message.setOperatorName(userInfo.getUsername());
        // 商户归属跟当前边界走：商户员工是本商户、平台自营是 0；
        // 顾客与跨商户（null）没有归属，保留调用方显式指定的值
        Long merchantId = MerchantContextHolder.currentMerchantId();
        if (merchantId != null) {
            message.setMerchantId(merchantId);
        }

        String fullTraceId = TraceIdGenerator.getCurFullTraceId();
        message.setTraceId(fullTraceId == null ? null : TraceIdGenerator.parseRootTraceId(fullTraceId));
        message.setIp(RequestContextUtil.getCurrentClientIp());

        HttpServletRequest request = RequestContextUtil.getCurrentRequest();
        if (request != null) {
            message.setRequestMethod(request.getMethod());
            message.setRequestUri(request.getRequestURI());
        }
        if (!StringUtils.hasText(message.getModule())) {
            log.warn("[oper-log] 审计未指定 module，operation={}", message.getOperation());
        }
    }
}

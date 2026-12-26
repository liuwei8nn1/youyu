package com.youyu.ai.interfaces.controller;

import com.youyu.ai.application.dto.AiCallRecordQueryRequest;
import com.youyu.ai.application.dto.AiConversationQueryRequest;
import com.youyu.ai.application.dto.AiUsageStatsQueryRequest;
import com.youyu.ai.application.service.AiObservabilityApplicationService;
import com.youyu.ai.interfaces.vo.AiCallRecordVO;
import com.youyu.ai.interfaces.vo.AiConversationDetailVO;
import com.youyu.ai.interfaces.vo.AiConversationTraceVO;
import com.youyu.ai.interfaces.vo.AiUsageStatVO;
import com.youyu.auth.api.model.Permission;
import com.youyu.common.context.UserType;
import com.youyu.common.model.Result;
import com.youyu.framework.context.web.resolver.ProxyRequest;
import com.youyu.framework.datasource.mybatis.Page;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI 运行观测（管理端只读）：调用账本、用量日统计、会话追踪。
 * <p>
 * 网关 {@code /api/ai/observability/**} StripPrefix=2；仅平台员工可访问，统一权限码 {@code ai:trace:view}。
 * 不提供任何写入口；账本请求/响应正文是否为空由落库开关决定。
 */
@Tag(name = "AI 运行观测", description = "AI 调用账本、用量统计与会话追踪只读查询")
@RestController
@RequestMapping("/observability")
public class AiObservabilityController {

    @Resource
    private AiObservabilityApplicationService observabilityApplicationService;

    @Operation(summary = "调用账本分页")
    @PostMapping("/call-record/page")
    @Permission(value = "ai:trace:view", userType = UserType.STAFF)
    public Result<Page<AiCallRecordVO>> pageCallRecords(ProxyRequest q,
                                                        @RequestBody(required = false) AiCallRecordQueryRequest request) {
        return Result.success(observabilityApplicationService.pageCallRecords(q.getPage(), request));
    }

    @Operation(summary = "调用账本详情（含请求/响应正文）")
    @GetMapping("/call-record/detail")
    @Permission(value = "ai:trace:view", userType = UserType.STAFF)
    public Result<AiCallRecordVO> callRecordDetail(@RequestParam("id") Long id) {
        return Result.success(observabilityApplicationService.callRecordDetail(id));
    }

    @Operation(summary = "用量日统计分页")
    @PostMapping("/usage-stat/page")
    @Permission(value = "ai:trace:view", userType = UserType.STAFF)
    public Result<Page<AiUsageStatVO>> pageUsageStats(ProxyRequest q,
                                                      @RequestBody(required = false) AiUsageStatsQueryRequest request) {
        return Result.success(observabilityApplicationService.pageUsageStats(q.getPage(), request));
    }

    @Operation(summary = "会话追踪分页（含已删除会话）")
    @PostMapping("/conversation/page")
    @Permission(value = "ai:trace:view", userType = UserType.STAFF)
    public Result<Page<AiConversationTraceVO>> pageConversations(
            ProxyRequest q, @RequestBody(required = false) AiConversationQueryRequest request) {
        return Result.success(observabilityApplicationService.pageConversations(q.getPage(), request));
    }

    @Operation(summary = "会话追踪详情")
    @GetMapping("/conversation/detail")
    @Permission(value = "ai:trace:view", userType = UserType.STAFF)
    public Result<AiConversationDetailVO> conversationDetail(@RequestParam("id") Long id) {
        return Result.success(observabilityApplicationService.conversationDetail(id));
    }
}
package com.youyu.ai.interfaces.controller;

import com.youyu.ai.application.dto.KnowledgeEvaluationStartRequest;
import com.youyu.ai.application.service.KnowledgeEvaluationRunService;
import com.youyu.ai.interfaces.vo.KnowledgeEvaluationDetailVO;
import com.youyu.ai.interfaces.vo.KnowledgeEvaluationRunVO;
import com.youyu.ai.interfaces.vo.KnowledgeEvaluationStartVO;
import com.youyu.ai.interfaces.vo.KnowledgeEvaluationSuiteVO;
import com.youyu.auth.api.model.Permission;
import com.youyu.common.context.UserType;
import com.youyu.common.model.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 知识库评测（管理端）：单篇资料发起评测、查看进度/报表/历史运行。
 * <p>
 * 查看复用 {@code ai:knowledge:view}（同页签只读），发起评测需要 {@code ai:evaluation:run} 权限。
 */
@Tag(name = "AI 知识库评测", description = "单篇资料的知识库检索/问答评测、异步任务与指标报告")
@RestController
@RequestMapping("/knowledge/evaluation")
public class AiKnowledgeEvaluationController {

    @Resource
    private KnowledgeEvaluationRunService runService;

    @Operation(summary = "内置评测用例列表")
    @GetMapping("/suites")
    @Permission(value = "ai:knowledge:view", userType = UserType.STAFF)
    public Result<List<KnowledgeEvaluationSuiteVO>> suites() {
        return Result.success(runService.listSuites());
    }

    @Operation(summary = "评测运行列表")
    @GetMapping("/runs")
    @Permission(value = "ai:knowledge:view", userType = UserType.STAFF)
    public Result<List<KnowledgeEvaluationRunVO>> runs() {
        return Result.success(runService.listRuns());
    }

    @Operation(summary = "评测运行详情与报告")
    @GetMapping("/detail")
    @Permission(value = "ai:knowledge:view", userType = UserType.STAFF)
    public Result<KnowledgeEvaluationDetailVO> detail(@RequestParam("id") Long id) {
        return Result.success(runService.detail(id));
    }

    @Operation(summary = "发起知识库评测")
    @PostMapping("/start")
    @Permission(value = "ai:evaluation:run", userType = UserType.STAFF)
    public Result<KnowledgeEvaluationStartVO> start(@Valid @RequestBody KnowledgeEvaluationStartRequest request) {
        return Result.success(runService.start(request));
    }
}
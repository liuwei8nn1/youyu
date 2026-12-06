package com.youyu.seckill.interfaces.controller;

import com.youyu.auth.api.model.Permission;
import com.youyu.common.model.Result;
import com.youyu.seckill.application.service.SeckillActivityApplicationService;
import com.youyu.seckill.interfaces.vo.PublicSeckillActivityVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * C 端秒杀浏览接口（匿名可访问）
 * <p>
 * 对外入口 {@code /api/seckill/public/**}（网关剥掉 {@code /api/seckill}），
 * 与员工管理接口分开，只暴露进行中 / 即将开始的活动。
 */
@Tag(name = "秒杀-公开", description = "C 端秒杀浏览接口（匿名可访问）")
@RestController
@RequestMapping("/public")
public class PublicSeckillController {

    @Resource
    private SeckillActivityApplicationService activityApplicationService;

    /**
     * 查询进行中 / 即将开始的秒杀活动
     */
    @Operation(summary = "C 端秒杀活动列表")
    @GetMapping("/list")
    @Permission(Permission.NONE)
    public Result<List<PublicSeckillActivityVO>> list() {
        return Result.success(activityApplicationService.listPublic());
    }
}

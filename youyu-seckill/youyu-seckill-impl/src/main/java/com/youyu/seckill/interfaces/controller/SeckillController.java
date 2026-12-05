package com.youyu.seckill.interfaces.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.alibaba.csp.sentinel.annotation.SentinelResource;
import com.alibaba.csp.sentinel.slots.block.BlockException;
import com.youyu.auth.api.model.Permission;
import com.youyu.common.exception.DomainException;
import com.youyu.common.model.Result;
import com.youyu.common.i18n.I18N;
import com.youyu.framework.context.UserContextUtils;
import com.youyu.seckill.application.dto.SeckillOrderResponse;
import com.youyu.seckill.application.service.SeckillActivityApplicationService;
import com.youyu.seckill.application.service.SeckillOrderApplicationService;
import com.youyu.seckill.application.dto.SeckillActivityRequest;
import com.youyu.seckill.constant.SeckillI18nKey;
import com.youyu.seckill.interfaces.vo.SeckillActivityVO;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import jakarta.annotation.Resource;

/**
 * 秒杀接口（对外）
 * <p>
 * 对外入口 {@code /api/seckill/**}（网关 {@code seckill-service} 路由
 * {@code Path=/api/seckill/**} + {@code StripPrefix=2} 剥掉 {@code /api/seckill}）。
 * <p>
 * <b>不写类级 {@code @RequestMapping}</b>：网关已用 {@code /api/seckill} 占掉「服务」层，
 * 再写一遍 {@code /seckill} 会让实际路径变成 {@code /api/seckill/seckill/xxx}（5 层），
 * 与 user/auth 服务的 4 层模型不一致。类级留空后，方法级映射即下游实际路径。
 * <p>
 * 路径约定见 {@code docs/规范/开发规范.md}「接口路径规范」：方法级单段、标识符走参数。
 */
@Slf4j
@Tag(name = "秒杀", description = "秒杀接口（对外）")
@RestController
@Permission(Permission.LOGIN)
public class SeckillController {

    @Resource
    private SeckillActivityApplicationService activityApplicationService;
    @Resource
    private SeckillOrderApplicationService seckillOrderService;
    /**
     * 查询所有秒杀活动
     */
    @Operation(summary = "查询所有秒杀活动")
    @GetMapping("/list")
    public Result<List<SeckillActivityVO>> listAll() {
        return Result.success(activityApplicationService.listAll());
    }

    /**
     * 查询秒杀活动详情
     */
    @Operation(summary = "查询秒杀活动详情")
    @GetMapping("/detail")
    public Result<SeckillActivityVO> getById(@RequestParam Long id) {
        if (id <= 0) {
            throw new IllegalArgumentException(I18N.msg(SeckillI18nKey.SECKILL_ACTIVITY_ID_INVALID));
        }
        SeckillActivityVO activity = activityApplicationService.getById(id);
        if (activity == null) {
            throw new DomainException(I18N.msg(SeckillI18nKey.SECKILL_ACTIVITY_NOT_FOUND));
        }
        return Result.success(activity);
    }

    /**
     * 创建秒杀活动
     */
    @Permission(Permission.STAFF)
    @Operation(summary = "创建秒杀活动")
    @PostMapping("/save")
    public Result<Void> save(@Valid @RequestBody SeckillActivityRequest request) {
        return activityApplicationService.createActivity(request);
    }

    /**
     * 更新秒杀活动
     */
    @Permission(Permission.STAFF)
    @Operation(summary = "更新秒杀活动")
    @PostMapping("/update")
    public Result<Void> update(@Valid @RequestBody SeckillActivityRequest request) {
        return activityApplicationService.updateActivity(request);
    }

    /**
     * 删除秒杀活动
     */
    @Permission(Permission.STAFF)
    @Operation(summary = "删除秒杀活动")
    @PostMapping("/delete")
    public Result<Void> delete(@RequestParam Long id) {
        if (id <= 0) {
            throw new IllegalArgumentException(I18N.msg(SeckillI18nKey.SECKILL_ACTIVITY_ID_INVALID));
        }
        // 应用服务负责缓存删除与数据库删除
        return activityApplicationService.deleteActivity(id);
    }

    /**
     * 发起秒杀
     *
     * @param productId 商品ID
     * @param userId    用户ID（从请求头获取）
     * @return 秒杀结果
     */
    @Operation(summary = "发起秒杀")
    @PostMapping("/seckill")
    @SentinelResource(value = "seckill", blockHandler = "seckillBlockHandler")
    public Result<SeckillOrderResponse> seckill(@RequestParam Long productId,
                                                @RequestHeader(UserContextUtils.USER_ID_HEADER) String userId,
                                                @RequestParam(value = "quantity", defaultValue = "1") Integer quantity) {
        // productId / userId / quantity 都是必填参数（@RequestParam 或 @RequestHeader），
        // 缺失时 Spring 已抛 MissingServletRequestParameterException，这里只校验取值范围
        I18N.assertFalse(productId <= 0);
        I18N.assertFalse(userId.isBlank());
        I18N.assertFalse(quantity <= 0);

        long uid;
        try {
            uid = Long.parseLong(userId);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(I18N.msg(SeckillI18nKey.SECKILL_USER_ID_FORMAT_INVALID));
        }
        return seckillOrderService.createSeckillOrder(uid, productId, quantity);
    }

    /**
     * 秒杀接口限流处理
     */
    public Result<SeckillOrderResponse> seckillBlockHandler(Long productId, String userId,
                                                             Integer quantity, BlockException ex) {
        log.warn("秒杀接口被限流，productId: {}, userId: {}", productId, userId);
        // 429 Too Many Requests：限流不是服务端故障，用 500 会让前端误判为系统崩溃并触发重试
        return Result.error(Result.TOO_MANY_REQUESTS, "系统繁忙，请稍后重试");
    }
}

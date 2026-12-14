package com.youyu.seckill.interfaces.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.alibaba.csp.sentinel.annotation.SentinelResource;
import com.alibaba.csp.sentinel.slots.block.BlockException;
import com.youyu.auth.api.model.Permission;
import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.context.UserType;
import com.youyu.common.exception.DomainException;
import com.youyu.common.exception.PermissionException;
import com.youyu.common.i18n.I18N;
import com.youyu.common.model.Result;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.framework.context.web.resolver.ProxyRequest;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.seckill.application.dto.SeckillActivityRequest;
import com.youyu.seckill.application.dto.SeckillOrderResponse;
import com.youyu.seckill.application.dto.SeckillOrderRequest;
import com.youyu.seckill.application.service.SeckillActivityApplicationService;
import com.youyu.seckill.application.service.SeckillOrderApplicationService;
import com.youyu.seckill.api.constant.SeckillI18nKey;
import com.youyu.seckill.interfaces.vo.SeckillActivityVO;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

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
 * <p>
 * 活动管理方法各自声明 {@code userType = UserType.STAFF}：方法级注解一旦存在，
 * 类级 {@code @Permission(LOGIN)} 完全不参与，漏写会丢掉员工身份校验。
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
     * 分页查询秒杀活动
     * <p>
     * 可见范围 = 当前商户边界（商户员工本店、平台员工自营 {@code 0}）。
     */
    @Operation(summary = "分页查询秒杀活动", description = "可见范围 = 当前商户边界（商户员工本店、平台员工自营 0）")
    @GetMapping("/list")
    @Permission(value = "seckill:activity:view", userType = UserType.STAFF)
    public Result<Page<SeckillActivityVO>> list(ProxyRequest q) {
        return Result.success(activityApplicationService.listPage(q.getPage()));
    }

    /**
     * 总台按商户查询秒杀活动（只读）
     * <p>
     * 与 {@code /list} 分开的理由：{@code /list} 的边界来自登录身份，这条的边界来自入参。
     *
     * @param q          分页上下文（page / pageSize）
     * @param merchantId 目标商户ID（必须是入驻商户，{@code > 0}）
     */
    @Operation(summary = "按商户查询秒杀活动（总台）", description = "平台专属只读入口，不改变登录身份自己的边界")
    @GetMapping("/platformList")
    @Permission(value = "platform:seckill:view", userType = UserType.STAFF)
    public Result<Page<SeckillActivityVO>> listByMerchant(ProxyRequest q,
                                                          @RequestParam("merchantId") Long merchantId) {
        // merchantId 缺失由 Spring 的必填参数校验挡掉（400）；0 是平台自营，不是「某个入驻商户」
        if (merchantId <= 0) {
            throw new IllegalArgumentException(I18N.msg(SeckillI18nKey.SECKILL_MERCHANT_ID_INVALID));
        }
        // 权限码是第一道闸（platform:seckill:view 只授平台角色）；这里再确认身份，
        // 权限码被误授时也不会变成跨商户读通道
        if (!UserContextHolder.getUserInfo().isPlatformStaff()) {
            throw new PermissionException(I18N.msg(BaseI18nKey.PLATFORM_STAFF_ONLY));
        }
        return Result.success(activityApplicationService.listPlatformPage(q.getPage(), merchantId));
    }

    /**
     * 查询秒杀活动详情
     */
    @Operation(summary = "查询秒杀活动详情")
    @GetMapping("/detail")
    @Permission(value = "seckill:activity:view", userType = UserType.STAFF)
    public Result<SeckillActivityVO> getById(@RequestParam Long id) {
        if (id <= 0) {
            throw new IllegalArgumentException(I18N.msg(SeckillI18nKey.SECKILL_ACTIVITY_ID_INVALID));
        }
        return Result.success(activityApplicationService.getById(id));
    }

    /**
     * 创建秒杀活动
     */
    @Operation(summary = "创建秒杀活动")
    @PostMapping("/save")
    @Permission(value = "seckill:activity:create", userType = UserType.STAFF)
    public Result<Void> save(@Valid @RequestBody SeckillActivityRequest request) {
        activityApplicationService.createActivity(request);
        return Result.success();
    }

    /**
     * 更新秒杀活动
     */
    @Operation(summary = "更新秒杀活动")
    @PostMapping("/update")
    @Permission(value = "seckill:activity:update", userType = UserType.STAFF)
    public Result<Void> update(@Valid @RequestBody SeckillActivityRequest request) {
        activityApplicationService.updateActivity(request);
        return Result.success();
    }

    /**
     * 删除秒杀活动
     */
    @Operation(summary = "删除秒杀活动")
    @PostMapping("/delete")
    @Permission(value = "seckill:activity:delete", userType = UserType.STAFF)
    public Result<Void> delete(@RequestParam Long id) {
        if (id <= 0) {
            throw new IllegalArgumentException(I18N.msg(SeckillI18nKey.SECKILL_ACTIVITY_ID_INVALID));
        }
        activityApplicationService.deleteActivity(id);
        return Result.success();
    }

    /**
     * 发起秒杀
     *
     * @param request 商品、数量和选定的收货地址
     * @return 秒杀结果
     */
    @Operation(summary = "发起秒杀", description = "占用配额前校验所选地址归属，并将提交时的地址快照传入订单消息")
    @PostMapping("/seckill")
    @SentinelResource(value = "seckill", blockHandler = "seckillBlockHandler")
    public Result<SeckillOrderResponse> seckill(@Valid @RequestBody SeckillOrderRequest request) {
        return seckillOrderService.createSeckillOrder(UserContextHolder.requireUserId(), request);
    }

    /**
     * 秒杀接口限流处理
     */
    public Result<SeckillOrderResponse> seckillBlockHandler(SeckillOrderRequest request, BlockException ex) {
        log.warn("秒杀接口被限流，productId: {}", request.getProductId());
        // 抛 DomainException 让 GlobalExceptionHandler 按 code 白名单设状态；
        // 429 是限流语义，不是服务端故障，不能用 500 让前端误判并触发重试。
        // 这里必须显式 throw：blockHandler 有返回值，编译器不认为 failWithCode 一定不返回。
        throw new DomainException(Result.TOO_MANY_REQUESTS, I18N.msg(SeckillI18nKey.SECKILL_SYSTEM_BUSY));
    }
}

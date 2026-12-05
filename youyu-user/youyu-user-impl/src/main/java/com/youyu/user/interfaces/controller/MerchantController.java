package com.youyu.user.interfaces.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.auth.api.model.Permission;
import com.youyu.common.model.Result;
import com.youyu.framework.context.web.resolver.ProxyRequest;
import com.youyu.user.application.dto.CreateMerchantRequest;
import com.youyu.user.application.dto.UpdateMerchantRequest;
import com.youyu.user.application.service.MerchantApplicationService;
import com.youyu.user.interfaces.vo.MerchantVO;
import com.youyu.user.interfaces.vo.ShopVO;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import jakarta.annotation.Resource;

/**
 * 商户管理控制器
 * <p>
 * <b>路由说明</b>：网关 {@code user-service} 路由为 {@code Path=/api/user/**} + {@code StripPrefix=2}，
 * 所以 {@code /api/user/merchant/xxx} 会被转发到本控制器的 {@code /merchant/xxx}。
 * <p>
 * <b>鉴权说明</b>：网关该路由只校验 {@code requiredUserType: LOGIN}，即任何登录身份都能进来，
 * 真正的边界在两处：
 * <ol>
 *     <li>本控制器的 {@code @Permission} —— 走 RBAC，商户角色没有 {@code merchant:*} 菜单，
 *         所以商户员工<b>根本调不到</b>商户管理接口</li>
 *     <li>{@code MerchantApplicationService} 的身份判断 —— 即使绕过注解（比如内部调用），
 *         商户员工也只能读写自己那一个商户</li>
 * </ol>
 */
@Slf4j
@Tag(name = "商户管理", description = "商户管理")
@RestController
@RequestMapping("/merchant")
public class MerchantController {

    @Resource
    private MerchantApplicationService merchantApplicationService;
    // ==================== 平台专属 ====================

    /**
     * 开通商户（建商户 + 初始化主账号 / 默认部门 / 默认岗位 / MERCHANT_OWNER 角色）
     *
     * @return merchantId / employeeId / identityId / deptId / postId
     */
    @Operation(summary = "开通商户（建商户 + 初始化主账号 / 默认部门 / 默认岗位 / MERCHANT_OWNER 角色）")
    @PostMapping("/create")
    @Permission("merchant:create")
    public Result<Map<String, Long>> createMerchant(@Valid @RequestBody CreateMerchantRequest request) {
        return Result.success(merchantApplicationService.createMerchant(request));
    }

    /**
     * 修改商户资料
     */
    @Operation(summary = "修改商户资料")
    @PostMapping("/update")
    @Permission("merchant:update")
    public Result<Void> updateMerchant(@Valid @RequestBody UpdateMerchantRequest request) {
        merchantApplicationService.updateMerchant(request);
        return Result.success();
    }

    /**
     * 变更营业状态（停业 / 恢复营业）
     * <p>
     * 独立于「修改资料」：停业是平台的处罚手段，不能由商户自己操作。
     */
    @Operation(summary = "变更营业状态（停业 / 恢复营业）")
    @PostMapping("/changeStatus")
    @Permission("merchant:update")
    public Result<Void> changeStatus(@RequestParam Long merchantId, @RequestParam Integer status) {
        merchantApplicationService.changeStatus(merchantId, status);
        return Result.success();
    }

    /**
     * 删除商户
     */
    @Operation(summary = "删除商户")
    @PostMapping("/delete")
    @Permission("merchant:delete")
    public Result<Boolean> deleteMerchant(@RequestParam Long merchantId) {
        return Result.success(merchantApplicationService.deleteMerchant(merchantId));
    }

    // ==================== 双方可用 ====================

    /**
     * 分页查询商户
     * <p>
     * 商户员工调用时只会拿到自己那一个商户。
     */
    @Operation(summary = "分页查询商户")
    @GetMapping("/list")
    @Permission("merchant:view")
    public Result<Page<MerchantVO>> listMerchants(
            ProxyRequest q,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "status", required = false) Integer status) {
        return Result.success(merchantApplicationService.listMerchants(q.getPage(), keyword, status));
    }

    /**
     * 商户详情
     */
    @Operation(summary = "商户详情")
    @GetMapping("detail")
    @Permission("merchant:view")
    public Result<MerchantVO> getMerchant(@RequestParam("merchantId") Long merchantId) {
        return Result.success(merchantApplicationService.getMerchant(merchantId));
    }

    /**
     * 当前登录者自己所属的商户
     * <p>
     * 商户后台首页用这个，不需要前端传 merchantId——从 token 里取，
     * 前端传了也拿不到别人的数据。
     */
    @Operation(summary = "当前登录者自己所属的商户")
    @GetMapping("/mine")
    @Permission(Permission.STAFF)
    public Result<MerchantVO> getMyMerchant() {
        return Result.success(merchantApplicationService.getMyMerchant());
    }

    // ==================== C 端 ====================

    /**
     * C 端店铺主页
     * <p>
     * 只返回展示信息，联系人不外泄（见 {@link ShopVO}）。
     * <p>
     * 当前网关 {@code user-service} 路由要求登录态，所以这里是「已登录顾客可访问」；
     * 若后续要做到完全免登录，需要在网关上单独为店铺页开一条放行路由。
     */
    @Operation(summary = "C 端店铺主页")
    @GetMapping("shop")
    @Permission(Permission.LOGIN)
    public Result<ShopVO> getShop(@RequestParam("merchantId") Long merchantId) {
        return Result.success(merchantApplicationService.getPublicShop(merchantId));
    }
}
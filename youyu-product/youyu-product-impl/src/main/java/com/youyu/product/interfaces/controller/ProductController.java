package com.youyu.product.interfaces.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.math.BigDecimal;
import java.util.List;

import com.youyu.auth.api.model.Permission;
import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.context.UserType;
import com.youyu.common.exception.PermissionException;
import com.youyu.common.i18n.I18N;
import com.youyu.common.model.Result;
import com.youyu.product.api.constant.ProductI18nKey;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.framework.context.web.resolver.ProxyRequest;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.product.api.dto.ProductDetailDTO;
import com.youyu.product.application.dto.ProductQueryRequest;
import com.youyu.product.application.service.ProductApplicationService;
import com.youyu.product.domain.model.*;
import com.youyu.product.interfaces.vo.ProductVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;
import jakarta.annotation.Resource;

/**
 * 商品接口（对外）
 * <p>
 * 对外入口 {@code /api/product/**}（网关 {@code product-service} 路由
 * {@code Path=/api/product/**} + {@code StripPrefix=2} 剥掉 {@code /api/product}）。
 * <p>
 * <b>不写类级 {@code @RequestMapping}</b>：网关已用 {@code /api/product} 占掉「服务」层，
 * 再写一遍 {@code /product} 会让实际路径变成 {@code /api/product/product/xxx}（5 层），
 * 与 user/auth 服务的 4 层模型不一致。类级留空后，方法级映射即下游实际路径。
 * <p>
 * 路径约定见 {@code docs/规范/开发规范.md}「接口路径规范」：方法级单段、标识符走参数。
 */
@Slf4j
@Tag(name = "商品", description = "商品接口（对外）")
@RestController
public class ProductController {

    @Resource
    private ProductApplicationService productApplicationService;
    @Permission(Permission.STAFF)
    @Operation(summary = "初始化商品库存")
    @PostMapping("/initStock")
    public Result<Void> initProductStock(@RequestParam Long productId, @RequestParam Long stock) {
        productApplicationService.initProductStock(productId, stock);
        return Result.success();
    }

    @Permission(value = "product:update", userType = UserType.STAFF)
    @Operation(summary = "调整商品库存（正数入库、负数出库）")
    @PostMapping("/adjustStock")
    public Result<Void> adjustStock(@RequestParam Long productId,
                                    @RequestParam Integer delta,
                                    @RequestParam(value = "remark", required = false) String remark) {
        productApplicationService.adjustStock(productId, delta, remark);
        return Result.success();
    }

    @Permission(value = "product:view", userType = UserType.STAFF)
    @Operation(summary = "分页查询商品", description = "可见范围 = 当前商户边界（商户员工本店、平台员工自营 0）")
    @GetMapping("/list")
    public Result<Page<ProductVO>> listProducts(ProxyRequest q, ProductQueryRequest request) {
        return Result.success(productApplicationService.listPage(q.getPage(), request));
    }

    /**
     * 总台按商户查询商品（只读）
     * <p>
     * 与 {@code /list} 分开的理由：{@code /list} 的边界来自登录身份，这条的边界来自入参。
     * 合成一个接口就要靠「传了 merchantId 就跨商户」隐式放宽边界，等于把越权面做进参数。
     *
     * @param q          分页上下文（page / pageSize）
     * @param merchantId 目标商户ID（必须是入驻商户，{@code > 0}）
     * @param request    查询条件
     * @return 该商户的商品分页结果
     */
    @Permission(value = "platform:product:view", userType = UserType.STAFF)
    @Operation(summary = "按商户查询商品（总台）", description = "平台专属只读入口，不改变登录身份自己的边界")
    @GetMapping("/platformList")
    public Result<Page<ProductVO>> listPlatformProducts(ProxyRequest q,
                                                        @RequestParam("merchantId") Long merchantId,
                                                        ProductQueryRequest request) {
        // merchantId 缺失由 Spring 的必填参数校验挡掉（400）；0 是平台自营，不是「某个入驻商户」
        if (merchantId <= 0) {
            throw new IllegalArgumentException(I18N.msg(ProductI18nKey.PRODUCT_MERCHANT_ID_INVALID));
        }
        // 权限码是第一道闸（platform:product:view 只授平台角色）；这里再确认身份，
        // 权限码被误授时也不会变成跨商户读通道
        if (!UserContextHolder.getUserInfo().isPlatformStaff()) {
            throw new PermissionException(I18N.msg(BaseI18nKey.PLATFORM_STAFF_ONLY));
        }
        return Result.success(productApplicationService.listPlatformPage(q.getPage(), merchantId, request));
    }

    @Operation(summary = "查询商品库存")
    @GetMapping("/stock")
    @Permission(Permission.NONE)
    public Result<Long> getProductStock(@RequestParam(name = "productId") Long productId) {
        return Result.success(productApplicationService.getProductStock(productId));
    }

    @Permission(value = "product:create", userType = UserType.STAFF)
    @Operation(summary = "创建商品")
    @PostMapping("/create")
    public Result<Long> createProduct(@RequestParam("productName") String productName,
                                      @RequestParam(value = "description", required = false) String description,
                                      @RequestParam("price") BigDecimal price,
                                      @RequestParam("stock") Long stock) {
        Long productId = productApplicationService.createProduct(productName, description, price, stock);
        return Result.success(productId);
    }

    @Permission(value = "product:update", userType = UserType.STAFF)
    @Operation(summary = "更新商品")
    @PostMapping("/update")
    public Result<Void> updateProduct(@RequestParam Long productId,
                                      @RequestParam(value = "productName", required = false) String productName,
                                      @RequestParam(value = "description", required = false) String description,
                                      @RequestParam(value = "price", required = false) BigDecimal price,
                                      @RequestParam(value = "version", required = false) Integer version) {
        productApplicationService.updateProduct(productId, productName, description, price, version);
        return Result.success();
    }

    @Permission(value = "product:update", userType = UserType.STAFF)
    @Operation(summary = "商品上架")
    @PostMapping("/putOnShelf")
    public Result<Void> putOnShelf(@RequestParam Long productId) {
        productApplicationService.putOnShelf(productId);
        return Result.success();
    }

    @Permission(value = "product:update", userType = UserType.STAFF)
    @Operation(summary = "商品下架")
    @PostMapping("/takeOffShelf")
    public Result<Void> takeOffShelf(@RequestParam Long productId) {
        productApplicationService.takeOffShelf(productId);
        return Result.success();
    }

    @Permission(value = "product:delete", userType = UserType.STAFF)
    @Operation(summary = "删除商品")
    @PostMapping("/delete")
    public Result<Void> deleteProduct(@RequestParam Long productId) {
        productApplicationService.deleteProduct(productId);
        return Result.success();
    }

    @Permission(Permission.STAFF)
    @Operation(summary = "创建商品分类")
    @PostMapping("/categoryCreate")
    public Result<Long> createCategory(@RequestParam(value = "categoryName") String categoryName,
                                       @RequestParam(value = "parentId", defaultValue = "0") Long parentId,
                                       @RequestParam(value = "level", required = false) Integer level,
                                       @RequestParam(value = "sortOrder", required = false) Integer sortOrder) {
        Long categoryId = productApplicationService.createCategory(categoryName, parentId, level, sortOrder);
        return Result.success(categoryId);
    }

    @Permission(Permission.LOGIN)
    @Operation(summary = "商品分类树")
    @GetMapping("/categoryTree")
    public Result<List<Category>> getCategoryTree() {
        List<Category> tree = productApplicationService.getCategoryTree();
        return Result.success(tree);
    }

    @Permission(Permission.LOGIN)
    @Operation(summary = "商品价格变动历史")
    @GetMapping("/priceHistory")
    public Result<List<PriceHistory>> getPriceHistory(@RequestParam Long productId,
                                                      @RequestParam(value = "limit", defaultValue = "10") Integer limit) {
        List<PriceHistory> history = productApplicationService.getPriceHistory(productId, limit);
        return Result.success(history);
    }

    @Permission(Permission.LOGIN)
    @Operation(summary = "商品库存流水")
    @GetMapping("/stockFlow")
    public Result<List<StockFlow>> getStockFlow(@RequestParam Long productId,
                                  @RequestParam(value = "limit", defaultValue = "10") Integer limit) {
        List<StockFlow> flows = productApplicationService.getStockFlow(productId, limit);
        return Result.success(flows);
    }

    /**
     * 根据商品ID查询商品详情（Feign 内部调用已迁到 {@code InternalProductController}）
     *
     * @param productId 商品ID
     * @return 商品详情
     */
    @Operation(summary = "根据商品ID查询商品详情（Feign 内部调用已迁到 {@code InternalProductController}）")
    @GetMapping("/detail")
    @Permission(Permission.LOGIN)
    public Result<ProductDetailDTO> getProductDetail(@RequestParam Long productId) {
        ProductDetailDTO productDetail = productApplicationService.getProductDetail(productId);
        return Result.success(productDetail);
    }
}

package com.youyu.product.interfaces.controller;

import java.math.BigDecimal;
import java.util.Locale;

import com.youyu.auth.api.model.Permission;
import com.youyu.framework.context.UserType;
import com.youyu.framework.context.UserInfo;
import com.youyu.framework.context.web.resolver.ProxyRequest;
import com.youyu.common.model.Result;
import com.youyu.product.api.dto.ProductDetailDTO;
import com.youyu.product.application.service.ProductApplicationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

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
@RestController
@RequiredArgsConstructor
public class ProductController {

    private final ProductApplicationService productApplicationService;

    @Permission(Permission.STAFF)
    @PostMapping("/initStock")
    public Result<Void> initProductStock(@RequestParam Long productId, @RequestParam Long stock) {
        try {
            productApplicationService.initProductStock(productId, stock);
            return Result.success();
        } catch (Exception e) {
            log.error("初始化库存失败", e);
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/stock")
    @Permission(Permission.NONE)
    public Result<Long> getProductStock(ProxyRequest q, @RequestParam(name = "productId") Long productId) {
        try {
            UserInfo userInfo = q.getUserInfo();
            Locale locale = q.getLocale();
            Long stock = productApplicationService.getProductStock(productId);
            return Result.success(stock);
        } catch (Exception e) {
            log.error("查询库存失败", e);
            return Result.error(e.getMessage());
        }
    }

    @Permission(value = "product:create", userType = UserType.STAFF)
    @PostMapping("/create")
    public Result<Long> createProduct(@RequestParam("productName") String productName,
                                      @RequestParam(value = "description", required = false) String description,
                                      @RequestParam("price") BigDecimal price,
                                      @RequestParam("stock") Long stock) {
        try {
            Long productId = productApplicationService.createProduct(productName, description, price, stock);
            return Result.success(productId);
        } catch (Exception e) {
            log.error("创建商品失败", e);
            return Result.error(e.getMessage());
        }
    }

    @Permission(Permission.STAFF)
    @PutMapping("/update")
    public Result<Void> updateProduct(@RequestParam Long productId,
                                      @RequestParam(value = "productName", required = false) String productName,
                                      @RequestParam(value = "description", required = false) String description,
                                      @RequestParam(value = "price", required = false) BigDecimal price) {
        try {
            productApplicationService.updateProduct(productId, productName, description, price);
            return Result.success();
        } catch (Exception e) {
            log.error("更新商品失败", e);
            return Result.error(e.getMessage());
        }
    }

    @Permission(Permission.STAFF)
    @PostMapping("/putOnShelf")
    public Result<Void> putOnShelf(@RequestParam Long productId) {
        try {
            productApplicationService.putOnShelf(productId);
            return Result.success();
        } catch (Exception e) {
            log.error("上架商品失败", e);
            return Result.error(e.getMessage());
        }
    }

    @Permission(Permission.STAFF)
    @PostMapping("/takeOffShelf")
    public Result<Void> takeOffShelf(@RequestParam Long productId) {
        try {
            productApplicationService.takeOffShelf(productId);
            return Result.success();
        } catch (Exception e) {
            log.error("下架商品失败", e);
            return Result.error(e.getMessage());
        }
    }

    @Permission(Permission.STAFF)
    @DeleteMapping("/delete")
    public Result<Void> deleteProduct(@RequestParam Long productId) {
        try {
            productApplicationService.deleteProduct(productId);
            return Result.success();
        } catch (Exception e) {
            log.error("删除商品失败", e);
            return Result.error(e.getMessage());
        }
    }

    @Permission(Permission.STAFF)
    @PostMapping("/categoryCreate")
    public Result<Long> createCategory(@RequestParam(value = "categoryName") String categoryName,
                                       @RequestParam(value = "parentId", defaultValue = "0") Long parentId,
                                       @RequestParam(value = "level", required = false) Integer level,
                                       @RequestParam(value = "sortOrder", required = false) Integer sortOrder) {
        try {
            Long categoryId = productApplicationService.createCategory(categoryName, parentId, level, sortOrder);
            return Result.success(categoryId);
        } catch (Exception e) {
            log.error("创建分类失败", e);
            return Result.error(e.getMessage());
        }
    }

    @Permission(Permission.LOGIN)
    @GetMapping("/categoryTree")
    public Result<?> getCategoryTree() {
        try {
            var tree = productApplicationService.getCategoryTree();
            return Result.success(tree);
        } catch (Exception e) {
            log.error("查询分类树失败", e);
            return Result.error(e.getMessage());
        }
    }

    @Permission(Permission.LOGIN)
    @GetMapping("/priceHistory")
    public Result<?> getPriceHistory(@RequestParam Long productId,
                                     @RequestParam(value = "limit", defaultValue = "10") Integer limit) {
        try {
            var history = productApplicationService.getPriceHistory(productId, limit);
            return Result.success(history);
        } catch (Exception e) {
            log.error("查询价格历史失败", e);
            return Result.error(e.getMessage());
        }
    }

    @Permission(Permission.LOGIN)
    @GetMapping("/stockFlow")
    public Result<?> getStockFlow(@RequestParam Long productId,
                                  @RequestParam(value = "limit", defaultValue = "10") Integer limit) {
        try {
            var flows = productApplicationService.getStockFlow(productId, limit);
            return Result.success(flows);
        } catch (Exception e) {
            log.error("查询库存流水失败", e);
            return Result.error(e.getMessage());
        }
    }

    /**
     * 根据商品ID查询商品详情（Feign 内部调用已迁到 {@code InternalProductController}）
     *
     * @param productId 商品ID
     * @return 商品详情
     */
    @GetMapping("/detail")
    @Permission(Permission.LOGIN)
    public Result<ProductDetailDTO> getProductDetail(@RequestParam Long productId) {
        try {
            ProductDetailDTO productDetail = productApplicationService.getProductDetail(productId);
            return Result.success(productDetail);
        } catch (Exception e) {
            log.error("查询商品详情失败，productId: {}", productId, e);
            return Result.error(e.getMessage());
        }
    }
}

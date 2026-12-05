package com.youyu.product.interfaces.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.youyu.auth.api.model.Permission;
import com.youyu.common.model.Result;
import com.youyu.product.application.service.ProductApplicationService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;
import jakarta.annotation.Resource;

/**
 * 库存接口（对外）
 * <p>
 * 对外入口 {@code /api/product/stock/**}（网关 {@code product-service} 路由
 * {@code Path=/api/product/**} + {@code StripPrefix=2} 剥掉 {@code /api/product}）。
 * <p>
 * 类级路径保留单段 {@code /stock}，用于区分「库存」与「商品」两个业务域；
 * 方法级映射不再出现 {@code /} 与路径变量。
 * <p>
 * 库存<b>查询</b>不在此处：与 {@code ProductController.getProductStock}（{@code /stock}，公开）重复，
 * 已删除，统一走 ProductController。
 * <p>
 * 路径约定见 {@code docs/规范/开发规范.md}「接口路径规范」。
 */
@Slf4j
@Tag(name = "库存", description = "库存接口（对外）")
@RestController
@RequestMapping("/stock")
public class StockController {

    @Resource
    private ProductApplicationService productApplicationService;

    @Permission(Permission.STAFF)
    @Operation(summary = "初始化商品库存")
    @PostMapping("/init")
    public Result<Void> initStock(@RequestParam Long productId, @RequestParam Long stock) {
        productApplicationService.initProductStock(productId, stock);
        return Result.success();
    }
}

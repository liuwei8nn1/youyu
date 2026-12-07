package com.youyu.product.interfaces.controller;

import com.youyu.auth.api.model.Permission;
import com.youyu.common.model.Result;
import com.youyu.framework.context.web.resolver.ProxyRequest;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.product.application.service.ProductApplicationService;
import com.youyu.product.interfaces.vo.PublicProductVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * C 端商品浏览接口（匿名可访问）
 * <p>
 * 对外入口 {@code /api/product/public/**}（网关剥掉 {@code /api/product}），
 * 与员工接口分开：员工接口走 {@code product:view} 权限，这里只暴露上架商品的公开字段。
 */
@Tag(name = "商品-公开", description = "C 端商品浏览接口（匿名可访问）")
@RestController
@RequestMapping("/public")
public class PublicProductController {

    @Resource
    private ProductApplicationService productApplicationService;

    /**
     * 分页查询上架商品
     */
    @Operation(summary = "C 端商品列表")
    @GetMapping("/list")
    @Permission(Permission.NONE)
    public Result<Page<PublicProductVO>> list(ProxyRequest q,
                                              @RequestParam(value = "keyword", required = false) String keyword) {
        return Result.success(productApplicationService.listPublicPage(q.getPage(), keyword));
    }

    /**
     * 查询上架商品详情
     */
    @Operation(summary = "C 端商品详情")
    @GetMapping("/detail")
    @Permission(Permission.NONE)
    public Result<PublicProductVO> detail(@RequestParam("productId") Long productId) {
        return Result.success(productApplicationService.getPublicProductDetail(productId));
    }
}

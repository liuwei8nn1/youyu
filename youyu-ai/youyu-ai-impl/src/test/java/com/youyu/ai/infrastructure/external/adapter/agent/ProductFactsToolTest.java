package com.youyu.ai.infrastructure.external.adapter.agent;

import com.youyu.common.exception.GenericErrorCode;
import com.youyu.common.model.Result;
import com.youyu.product.api.client.ProductFeignClient;
import com.youyu.product.api.dto.ProductDetailDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 商品事实只读工具：商品 ID 只取运行上下文；结果只含名称 / 卖点描述 / 是否上架 / 是否有货；
 * 查不到与调用异常不抛错。
 */
class ProductFactsToolTest {

    private final ProductFeignClient productFeignClient = mock(ProductFeignClient.class);
    private final ProductFactsTool tool = new ProductFactsTool();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(tool, "productFeignClient", productFeignClient);
    }

    @Test
    @DisplayName("有商品上下文：只返回白名单字段，不含价格 / 库存数字 / 秒杀等内部信息")
    void returnsWhitelistedFactsOnly() {
        ProductDetailDTO product = new ProductDetailDTO();
        product.setProductId(888L);
        product.setMerchantId(7L);
        product.setProductName(" 丹东草莓 ");
        product.setDescription(" 产地直发，坏果包赔 ");
        product.setPrice(new BigDecimal("99.90"));
        product.setStock(37L);
        product.setStatus(1);
        product.setSeckill(true);
        when(productFeignClient.getProductDetail(888L)).thenReturn(Result.success(product));

        String result = tool.getProductFacts(toolContext("888"));

        assertTrue(result.contains("商品名称：丹东草莓"), result);
        assertTrue(result.contains("卖点描述：产地直发，坏果包赔"), result);
        assertTrue(result.contains("是否上架：已上架"), result);
        assertTrue(result.contains("是否有货：有货"), result);
        assertFalse(result.contains("99.90"), "不能下发实时价格: " + result);
        assertFalse(result.contains("37"), "不能下发库存数字: " + result);
        assertFalse(result.contains("秒杀"), "不能下发活动配置: " + result);
        assertFalse(result.contains("888"), "不回显内部商品 ID: " + result);
        assertFalse(result.contains("商户"), "不回显商户信息: " + result);
    }

    @Test
    @DisplayName("已上架但无库存：正常返回卖点描述 + 已上架 + 无货")
    void onShelfButOutOfStock() {
        ProductDetailDTO product = new ProductDetailDTO();
        product.setProductName("测试商品");
        product.setStock(0L);
        product.setStatus(1);
        when(productFeignClient.getProductDetail(888L)).thenReturn(Result.success(product));

        String result = tool.getProductFacts(toolContext("888"));

        assertTrue(result.contains("卖点描述：（无）"), result);
        assertTrue(result.contains("是否上架：已上架"), result);
        assertTrue(result.contains("是否有货：无货"), result);
    }

    @Test
    @DisplayName("商品不存在 / 已删除 / 未上架（业务拒绝码）：工具降级为「未查到在架信息」固定提示")
    void expectedBusinessRejectionsDegradeToNotFound() {
        // 真实契约：ProductApplicationService.getProductDetail 对不存在 / 下架 / 已删除商品抛业务异常，
        // 分别对应 RESOURCE_NOT_FOUND(404001) 与 STATE_NOT_ALLOWED(409003)
        when(productFeignClient.getProductDetail(888L))
                .thenReturn(Result.error(GenericErrorCode.RESOURCE_NOT_FOUND.code(), "商品不存在"));
        String notFound = tool.getProductFacts(toolContext("888"));
        assertTrue(notFound.contains("未查到该商品的在架信息"), notFound);
        assertTrue(notFound.contains("商品详情页"), notFound);
        assertTrue(ProductFactsTool.consumeFailureHint() == null, "业务上的查不到不算工具执行失败");

        when(productFeignClient.getProductDetail(888L))
                .thenReturn(Result.error(GenericErrorCode.STATE_NOT_ALLOWED.code(), "商品未上架"));
        String offShelf = tool.getProductFacts(toolContext("888"));
        assertTrue(offShelf.contains("未查到该商品的在架信息"), offShelf);
        assertTrue(ProductFactsTool.consumeFailureHint() == null, "业务上的查不到不算工具执行失败");
    }

    @Test
    @DisplayName("非预期失败响应 / 成功但无数据：按工具执行失败处理，不记成正常的查无商品")
    void unexpectedFailureAndEmptyDataAreMarkedAsToolFailure() {
        when(productFeignClient.getProductDetail(888L))
                .thenReturn(Result.error(GenericErrorCode.INTERNAL_ERROR.code(), "系统异常"));
        String serverError = tool.getProductFacts(toolContext("888"));
        assertTrue(serverError.contains("暂时无法查询"), serverError);
        assertEquals(ProductFactsTool.FAILURE_ERROR, ProductFactsTool.consumeFailureHint());

        when(productFeignClient.getProductDetail(888L))
                .thenReturn(Result.error(GenericErrorCode.BUSINESS_FAILED.code(), "操作失败"));
        String businessFailed = tool.getProductFacts(toolContext("888"));
        assertTrue(businessFailed.contains("暂时无法查询"), businessFailed);
        assertEquals(ProductFactsTool.FAILURE_ERROR, ProductFactsTool.consumeFailureHint());

        when(productFeignClient.getProductDetail(888L)).thenReturn(Result.success(null));
        String emptyData = tool.getProductFacts(toolContext("888"));
        assertTrue(emptyData.contains("暂时无法查询"), emptyData);
        assertEquals(ProductFactsTool.FAILURE_ERROR, ProductFactsTool.consumeFailureHint());
    }

    @Test
    @DisplayName("卖点描述过长时截断")
    void longDescriptionIsTruncated() {
        ProductDetailDTO product = new ProductDetailDTO();
        product.setProductName("测试商品");
        product.setDescription("卖".repeat(500));
        product.setStock(1L);
        product.setStatus(1);
        when(productFeignClient.getProductDetail(888L)).thenReturn(Result.success(product));

        String result = tool.getProductFacts(toolContext("888"));

        String descriptionLine = result.lines().filter(line -> line.startsWith("卖点描述：")).findFirst().orElseThrow();
        assertTrue(descriptionLine.length() <= "卖点描述：".length() + 300, "描述需要截断到 300 字以内");
    }

    @Test
    @DisplayName("没有商品上下文：不调用商品服务，返回明确提示")
    void noProductContextDoesNotCallFeign() {
        String noContext = tool.getProductFacts(null);
        String emptyContext = tool.getProductFacts(new ToolContext(Map.of()));

        assertTrue(noContext.contains("没有关联具体商品"), noContext);
        assertTrue(emptyContext.contains("没有关联具体商品"), emptyContext);
        verify(productFeignClient, never()).getProductDetail(org.mockito.ArgumentMatchers.anyLong());
    }

    @Test
    @DisplayName("查不到 / 业务失败 / 调用异常：都不抛错，引导看商品详情页")
    void notFoundAndFailuresDegradeGracefully() {
        when(productFeignClient.getProductDetail(888L)).thenReturn(Result.error("404", "商品不存在"));
        assertTrue(tool.getProductFacts(toolContext("888")).contains("商品详情页"));

        when(productFeignClient.getProductDetail(888L)).thenReturn(null);
        assertTrue(tool.getProductFacts(toolContext("888")).contains("商品详情页"));

        when(productFeignClient.getProductDetail(888L)).thenThrow(new IllegalStateException("connection refused"));
        assertTrue(tool.getProductFacts(toolContext("888")).contains("商品详情页"));
        assertEquals(ProductFactsTool.FAILURE_ERROR, ProductFactsTool.consumeFailureHint());
    }

    @Test
    @DisplayName("调用超时：返回固定提示并写入超时提示码，供拦截器记为 TIMEOUT 而非成功")
    void timeoutSetsFailureHintForInterceptor() {
        when(productFeignClient.getProductDetail(888L)).thenThrow(new RuntimeException("Read timed out"));

        String result = tool.getProductFacts(toolContext("888"));

        assertTrue(result.contains("暂时无法查询"), result);
        assertEquals(ProductFactsTool.FAILURE_TIMEOUT, ProductFactsTool.consumeFailureHint());
        // 消费后清空，不污染下一次调用
        assertTrue(ProductFactsTool.consumeFailureHint() == null);
    }

    private ToolContext toolContext(String productId) {
        return new ToolContext(Map.of(RequestContextInterceptor.CONTEXT_PRODUCT_ID, productId));
    }
}

package com.youyu.ai.infrastructure.external.adapter.agent;

import com.youyu.common.exception.GenericErrorCode;
import com.youyu.common.model.Result;
import com.youyu.common.util.StringUtil;
import com.youyu.product.api.client.ProductFeignClient;
import com.youyu.product.api.dto.ProductDetailDTO;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Locale;

/**
 * 商品事实只读工具：查用户当前正在咨询的商品的公开基本信息。
 * <p>
 * <b>边界</b>：
 * <ul>
 *   <li>商品 ID 只从本轮请求上下文（{@link RequestContextInterceptor#CONTEXT_PRODUCT_ID}）取，
 *       不接受模型入参，模型不能自行切换到其他商品；</li>
 *   <li>只返回名称、卖点描述（截断）、是否上架、是否有货；价格、库存数字、规格、类目、活动配置不下发；</li>
 *   <li>查不到 / 调用异常不抛错，返回固定引导文案，不拖垮整段回答；</li>
 *   <li>结果由本类按字段白名单组装，已在 {@link ToolPayloadPolicy} 登记为可原样落库的工具。</li>
 * </ul>
 */
@Slf4j
@Component
public class ProductFactsTool {

    /** 工具名（模型工具调用名 + 脱敏白名单键） */
    static final String TOOL_NAME = "getProductFacts";

    /** 卖点描述最大保留字符数（商品描述可能很长，避免撑大上下文与工具账本） */
    private static final int DESCRIPTION_MAX_CHARS = 300;

    private static final String NO_PRODUCT = "当前问题没有关联具体商品，无法查询商品信息。如用户询问具体商品，请引导其在商品详情页查看。";

    private static final String NOT_FOUND = "未查到该商品的在架信息（商品可能已下架或不存在），请以商品详情页为准。";

    private static final String UNAVAILABLE = "暂时无法查询该商品信息，请以商品详情页为准。";

    /** 工具内部降级提示：超时（同线程传给 ToolCallInterceptor 记 TIMEOUT，不抛异常打断整段回答） */
    static final String FAILURE_TIMEOUT = "TOOL_TIMEOUT";

    /** 工具内部降级提示：调用失败（同线程传给 ToolCallInterceptor 记 FAIL） */
    static final String FAILURE_ERROR = "TOOL_ERROR";

    /**
     * 工具把异常吞掉后返回固定文案，框架会当成正常结果；
     * 这里用同线程提示把真实结果状态带给 {@link ToolCallInterceptor}，保证账本 / SSE 不把失败记成成功。
     */
    private static final ThreadLocal<String> FAILURE_HINT = new ThreadLocal<>();

    static void clearFailureHint() {
        FAILURE_HINT.remove();
    }

    static String consumeFailureHint() {
        String hint = FAILURE_HINT.get();
        FAILURE_HINT.remove();
        return hint;
    }

    /** 供框架异常处理器 / 拦截器在同一线程标记工具执行失败（不依赖异常文本） */
    static void markFailure(String hint) {
        FAILURE_HINT.set(hint);
    }

    @Resource
    private ProductFeignClient productFeignClient;

    /** 是否启用商品事实工具（关闭后 Agent 不注册该工具） */
    @Value("${youyu.ai.tool.product-facts.enabled:true}")
    private boolean enabled = true;

    public boolean isEnabled() {
        return enabled;
    }

    /**
     * 查询当前咨询商品的公开基本信息。
     *
     * @param toolContext Spring AI 工具上下文（来自本轮请求 metadata，含商品 ID）
     * @return 白名单字段拼接的文本；未关联商品 / 查不到 / 异常时返回固定提示
     */
    @Tool(name = TOOL_NAME, description = "查询用户当前正在咨询的商品的公开基本信息：名称、卖点描述、是否上架、是否有货。"
            + "用户问当前商品是什么、有什么特点或卖点时调用；不需要入参。"
            + "不包含价格、库存数量、规格参数、类目或活动/秒杀信息，且只能查询当前咨询的商品。")
    public String getProductFacts(ToolContext toolContext) {
        FAILURE_HINT.remove();
        Long productId = productIdOf(toolContext);
        if (productId == null) {
            return NO_PRODUCT;
        }
        Result<ProductDetailDTO> result;
        try {
            result = productFeignClient.getProductDetail(productId);
        } catch (RuntimeException e) {
            log.warn("商品事实工具调用商品服务失败: productId={}", productId, e);
            FAILURE_HINT.set(isTimeout(e) ? FAILURE_TIMEOUT : FAILURE_ERROR);
            return UNAVAILABLE;
        }
        if (result == null) {
            log.warn("商品事实工具调用商品服务返回空响应: productId={}", productId);
            FAILURE_HINT.set(FAILURE_ERROR);
            return UNAVAILABLE;
        }
        if (result.isSuccess()) {
            if (result.getData() == null) {
                log.warn("商品事实工具调用商品服务返回空数据: productId={}", productId);
                FAILURE_HINT.set(FAILURE_ERROR);
                return UNAVAILABLE;
            }
            return format(result.getData());
        }
        // 商品不存在 / 已删除 / 未上架（业务拒绝）是正常的「查不到」结果；其他错误码按下游异常处理
        if (isExpectedNotFound(result.getCode())) {
            log.info("商品事实工具未查到在架商品: productId={}, code={}, message={}", productId,
                    result.getCode(), result.getMessage());
            return NOT_FOUND;
        }
        log.warn("商品事实工具调用商品服务返回失败: productId={}, code={}, message={}", productId,
                result.getCode(), result.getMessage());
        FAILURE_HINT.set(FAILURE_ERROR);
        return UNAVAILABLE;
    }

    /** 商品服务对「不存在 / 已删除 / 未上架」的业务拒绝码（见 ProductApplicationService#getProductDetail） */
    private static boolean isExpectedNotFound(String code) {
        return GenericErrorCode.RESOURCE_NOT_FOUND.code().equals(code)
                || GenericErrorCode.STATE_NOT_ALLOWED.code().equals(code);
    }

    /** 异常链里识别超时（连接 / 读取超时、Feign RetryableException 等） */
    private static boolean isTimeout(Throwable error) {
        Throwable current = error;
        while (current != null && current.getCause() != current) {
            String name = current.getClass().getSimpleName().toLowerCase(Locale.ROOT);
            String message = current.getMessage() == null ? "" : current.getMessage().toLowerCase(Locale.ROOT);
            if (name.contains("timeout") || message.contains("timeout") || message.contains("timed out")
                    || message.contains("超时")) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private static String format(ProductDetailDTO product) {
        boolean onShelf = product.getStatus() != null && product.getStatus() == 1;
        boolean inStock = product.getStock() != null && product.getStock() > 0;
        String description = StringUtils.hasText(product.getDescription())
                ? StringUtil.truncate(product.getDescription().trim(), DESCRIPTION_MAX_CHARS)
                : "（无）";
        return "商品名称：" + (StringUtils.hasText(product.getProductName()) ? product.getProductName().trim() : "（无）")
                + "\n卖点描述：" + description
                + "\n是否上架：" + (onShelf ? "已上架" : "未上架")
                + "\n是否有货：" + (inStock ? "有货" : "无货");
    }

    private static Long productIdOf(ToolContext toolContext) {
        if (toolContext == null || toolContext.getContext() == null) {
            return null;
        }
        Object value = toolContext.getContext().get(RequestContextInterceptor.CONTEXT_PRODUCT_ID);
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(value.toString().trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}

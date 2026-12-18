package com.youyu.ai.infrastructure.external.adapter.order;

import com.youyu.common.model.Result;
import com.youyu.order.api.client.OrderFeignClient;
import com.youyu.order.api.dto.OrderSummaryDTO;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 订单上下文提供器：从订单服务拉取当前登录用户最近的订单摘要，格式化为系统提示词片段。
 * <p>
 * <b>数据边界</b>：
 * <ul>
 *   <li>{@code userId} 由 Controller 从登录态解析后逐层传入，不来自请求参数，也不交给模型决定；</li>
 *   <li>订单服务侧按 {@code user_id} 过滤并只返回白名单字段（{@link OrderSummaryDTO} 不含地址、电话、支付流水号）；</li>
 *   <li>格式化后的文本只拼进本轮系统提示，不写入会话消息、不持久化；</li>
 *   <li>限制最近条数，只保留查询订单所需的最小信息。</li>
 * </ul>
 * <p>
 * 调用失败（订单服务不可用 / 返回非成功码）静默降级：返回空字符串，不影响对话主流程。
 */
@Slf4j
@Component
public class OrderContextProvider {

    /** 每批最多取的订单条数（与订单服务侧上限一致，防止上下文被订单列表撑爆） */
    private static final int MAX_ORDER_LIMIT = 20;

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    @Resource
    private OrderFeignClient orderFeignClient;

    /**
     * 构建订单上下文文本（最多取最近的 N 条订单）。
     *
     * @param userId 登录用户 ID（必须来自登录态；为空直接返回空，不发起远程调用）
     * @param limit  最多取多少条（夹在 1-20）
     * @return 格式化的订单摘要文本；无订单或调用失败时返回空字符串
     */
    public String buildOrderContext(Long userId, int limit) {
        if (userId == null || userId <= 0) {
            return "";
        }
        int safeLimit = Math.max(1, Math.min(limit, MAX_ORDER_LIMIT));
        List<OrderSummaryDTO> orders;
        try {
            Result<List<OrderSummaryDTO>> result = orderFeignClient.listByUser(userId, safeLimit);
            if (result == null || !result.isSuccess()) {
                log.warn("获取用户订单摘要失败: userId={}, code={}, message={}",
                        userId, result == null ? null : result.getCode(),
                        result == null ? null : result.getMessage());
                return "";
            }
            orders = result.getData();
        } catch (RuntimeException e) {
            log.warn("获取用户订单摘要异常: userId={}", userId, e);
            return "";
        }
        if (orders == null || orders.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder("\n\n当前登录用户本人最近的订单摘要（仅本人，最多 ")
                .append(orders.size())
                .append(" 条；回答订单相关问题时以此为准，不要编造未列出的订单）：\n");
        int index = 1;
        for (OrderSummaryDTO o : orders) {
            sb.append(index).append(". ")
                    .append("订单ID: ").append(o.getOrderId())
                    .append(" | 商品: ").append(nullToDash(o.getProductName()))
                    .append(o.getProductId() != null ? "（商品ID: " + o.getProductId() + "）" : "")
                    .append(" | 单价: ").append(money(o.getProductPrice())).append("元")
                    .append(" ×").append(o.getQuantity() != null ? o.getQuantity() : 1)
                    .append(" | 实付: ").append(money(o.getAmount())).append("元")
                    .append(" | 类型: ").append(orderTypeText(o.getOrderType()))
                    .append(" | 状态: ").append(statusText(o.getStatus()))
                    .append(" | 下单时间: ").append(timeText(o.getCreateTime()));
            if (o.getPayTime() != null) {
                sb.append(" | 支付时间: ").append(timeText(o.getPayTime()));
            }
            sb.append("\n");
            index++;
        }
        return sb.toString();
    }

    private String statusText(Integer status) {
        if (status == null) {
            return "未知";
        }
        return switch (status) {
            case 0 -> "待支付";
            case 1 -> "已支付";
            case 2 -> "已发货";
            case 3 -> "已完成";
            case 4 -> "已取消";
            default -> "未知";
        };
    }

    private String orderTypeText(String orderType) {
        return "SECKILL".equals(orderType) ? "秒杀订单" : "普通订单";
    }

    /** 订单金额库内单位是元（DECIMAL(10,2)），这里只做展示格式化，不做分/元换算 */
    private String money(BigDecimal value) {
        return value == null ? "-" : value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private String timeText(LocalDateTime time) {
        return time == null ? "-" : time.format(TIME_FMT);
    }

    private String nullToDash(String value) {
        return value == null || value.isBlank() ? "-" : value;
    }
}

package com.youyu.gateway.config;

import com.alibaba.csp.sentinel.adapter.gateway.common.SentinelGatewayConstants;
import com.alibaba.csp.sentinel.adapter.gateway.common.rule.GatewayFlowRule;
import com.alibaba.csp.sentinel.adapter.gateway.common.rule.GatewayParamFlowItem;
import com.youyu.framework.context.UserContextUtils;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 网关限流规则「代码写法」可运行示例（原 GatewaySentinelConfig.initFlowRulesExample 迁移至此）。
 * <p>
 * 三类限流维度的 {@link GatewayFlowRule} 构建写法，断言即文档：
 * <ol>
 *   <li>路由级别限流：resource = 路由 ID，不设置 paramItem —— 保护后端服务总 QPS</li>
 *   <li>IP 级别限流：paramItem.parseStrategy = CLIENT_IP —— 防止单 IP 刷接口</li>
 *   <li>用户ID 限流：paramItem.parseStrategy = HEADER + fieldName = YY-User-Id
 *       （由 JwtFilter 设置；未登录用户没有该 Header，不会触发此规则）</li>
 * </ol>
 * <p>
 * 实际运行的规则由 Nacos 数据源（prod）或 sentinel-default-rules/gateway-flow-rules.json（dev）
 * 加载，见 {@link GatewaySentinelConfig}——本测试只演示构建写法，不向规则管理器装载。
 */
class GatewayFlowRulesExampleTest {

    @Test
    void buildRouteIpAndUserLevelRules() {
        Set<GatewayFlowRule> rules = new HashSet<>();

        // ========================================
        // 示例1: 路由级别限流 (保护后端服务)
        // ========================================
        // 订单服务: 总 QPS = 1000
        rules.add(new GatewayFlowRule("order-service")
                .setCount(1000)
                .setIntervalSec(1));

        // 秒杀服务: 总 QPS = 500 (更严格)
        rules.add(new GatewayFlowRule("seckill-service")
                .setCount(500)
                .setIntervalSec(1));

        // ========================================
        // 示例2: IP 级别限流 (防止单 IP 刷接口)
        // ========================================
        // 订单服务: 单 IP 每秒最多 50 次
        rules.add(new GatewayFlowRule("order-service")
                .setCount(50)
                .setIntervalSec(1)
                .setParamItem(new GatewayParamFlowItem()
                        .setParseStrategy(SentinelGatewayConstants.PARAM_PARSE_STRATEGY_CLIENT_IP)));

        // 认证服务: 单 IP 每秒最多 5 次 (防止暴力破解)
        rules.add(new GatewayFlowRule("auth-public")
                .setCount(5)
                .setIntervalSec(1)
                .setParamItem(new GatewayParamFlowItem()
                        .setParseStrategy(SentinelGatewayConstants.PARAM_PARSE_STRATEGY_CLIENT_IP)));

        // ========================================
        // 示例3: 用户ID 级别限流 (防止单用户频繁请求)
        // ========================================
        // 订单服务: 单用户每秒最多 5 次
        rules.add(new GatewayFlowRule("order-service")
                .setCount(5)
                .setIntervalSec(1)
                .setParamItem(new GatewayParamFlowItem()
                        .setParseStrategy(SentinelGatewayConstants.PARAM_PARSE_STRATEGY_HEADER)
                        .setFieldName(UserContextUtils.USER_ID_HEADER)));

        // 秒杀服务: 单用户每秒最多 1 次 (严格限制)
        rules.add(new GatewayFlowRule("seckill-service")
                .setCount(1)
                .setIntervalSec(1)
                .setParamItem(new GatewayParamFlowItem()
                        .setParseStrategy(SentinelGatewayConstants.PARAM_PARSE_STRATEGY_HEADER)
                        .setFieldName(UserContextUtils.USER_ID_HEADER)));

        // ---- 断言：三类维度构建无误（同 resource 不同 paramItem 在 Set 里是不同条目）----
        assertEquals(6, rules.size());
        for (GatewayFlowRule rule : rules) {
            assertNotNull(rule.getResource());
            assertTrue(rule.getCount() > 0);
        }
        // 路由级（无 paramItem）与参数级（有 paramItem）都齐
        List<GatewayFlowRule> withParam = rules.stream()
                .filter(r -> r.getParamItem() != null).toList();
        assertEquals(4, withParam.size());
        assertTrue(withParam.stream().allMatch(r ->
                r.getParamItem().getParseStrategy() == SentinelGatewayConstants.PARAM_PARSE_STRATEGY_CLIENT_IP
                        || (r.getParamItem().getParseStrategy() == SentinelGatewayConstants.PARAM_PARSE_STRATEGY_HEADER
                        && UserContextUtils.USER_ID_HEADER.equals(r.getParamItem().getFieldName()))));
        // 不执行 GatewayRuleManager.loadRules(rules) —— 实际规则由 Nacos 数据源或本地 JSON 加载
    }
}

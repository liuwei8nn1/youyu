package com.youyu.gateway.config;

import com.alibaba.csp.sentinel.adapter.gateway.common.rule.GatewayFlowRule;
import com.alibaba.csp.sentinel.adapter.gateway.common.api.ApiDefinition;
import com.alibaba.csp.sentinel.adapter.gateway.common.api.ApiPathPredicateItem;
import com.alibaba.csp.sentinel.adapter.gateway.common.api.ApiPredicateItem;
import com.alibaba.csp.sentinel.adapter.gateway.common.rule.GatewayRuleManager;
import com.alibaba.csp.sentinel.adapter.gateway.common.api.GatewayApiDefinitionManager;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Gateway Sentinel 限流配置
 * <p>
 * 职责：
 * 1. 初始化 Gateway 限流规则（从 Nacos 加载，本地提供默认值）
 * 2. 配置 API 分组（可选，用于更精细的限流控制）
 * <p>
 * 限流维度：
 * - 路由级别限流：针对每个路由的总 QPS
 * - IP 级别限流：防止单个 IP 刷接口
 * - 用户ID 级别限流：防止单个用户频繁请求
 * <p>
 * 注意：
 * - Gateway 使用单机模式限流，性能最优
 * - 如需分布式精准限流，建议使用业务层的 Redis 方案
 * - 三类维度（路由 / IP / 用户）的 {@link GatewayFlowRule} 代码写法示例见
 *   测试类 {@code GatewayFlowRulesExampleTest}（可运行的文档）
 */
@Slf4j
@Configuration
public class GatewaySentinelConfig {

    @Value("${spring.cloud.nacos.config.enabled}")
    private Boolean enable = false;

    @PostConstruct
    public void init() {
        log.info("========== 初始化 Gateway Sentinel 配置 ==========");
        
        // 1. 初始化 API 分组（可选）
        initApiDefinitions();
        
        // 2. 限流规则加载策略:
        //    - 如果启用了 Nacos: 由 GatewayNacosSentinelConfigInitializer 写入默认值到 Nacos,
        //      Sentinel 数据源会自动从 Nacos 加载,此方法不执行
        //    - 如果未启用 Nacos: 从本地 JSON 文件加载默认规则
        if (!enable) {
            log.info("Nacos 未启用,从本地 JSON 文件加载限流规则");
            initFlowRulesFromJson();
        } else {
            log.info("Nacos 已启用,限流规则将从 Nacos 自动加载");
        }
        
        log.info("========== Gateway Sentinel 配置初始化完成 ==========");
    }


    /**
     * 初始化 API 分组定义
     * <p>
     * API 分组可以将多个路径归为一组，然后对整个组进行限流
     * 例如：将所有订单相关接口归为 "order-api" 组
     */
    private void initApiDefinitions() {
        Set<ApiDefinition> definitions = new HashSet<>();

        // 订单相关 API 分组
        // 注意路径必须与网关路由的对外路径一致（order-service 路由是 /api/orders/**），
        // 否则该组的限流规则永远不会命中，看起来像「限流没生效」
        ApiDefinition orderApi = new ApiDefinition("order-api")
            .setPredicateItems(new HashSet<ApiPredicateItem>() {{
                add(new ApiPathPredicateItem().setPattern("/api/orders/**"));
                add(new ApiPathPredicateItem().setPattern("/api/seckill/**"));
            }});
        definitions.add(orderApi);

        // 示例：商品相关 API 分组
        ApiDefinition productApi = new ApiDefinition("product-api")
            .setPredicateItems(new HashSet<ApiPredicateItem>() {{
                add(new ApiPathPredicateItem().setPattern("/api/product/**"));
            }});
        definitions.add(productApi);

        GatewayApiDefinitionManager.loadApiDefinitions(definitions);
        log.info("API 分组定义已加载: {}", definitions.size());
    }

    /**
     * 从本地 JSON 文件加载限流规则 (仅在未启用 Nacos 时执行)
     * <p>
     * 此方法读取 sentinel-default-rules/gateway-flow-rules.json 并加载规则
     */
    private void initFlowRulesFromJson() {
        try {
            // 读取 JSON 文件
            ClassPathResource resource = new ClassPathResource("sentinel-default-rules/gateway-flow-rules.json");
            if (!resource.exists()) {
                log.warn("限流规则配置文件不存在: sentinel-default-rules/gateway-flow-rules.json");
                return;
            }

            // 解析 JSON
            String jsonContent = new String(resource.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            List<GatewayFlowRule> ruleList = com.alibaba.fastjson2.JSON.parseArray(jsonContent, GatewayFlowRule.class);
            
            if (ruleList != null && !ruleList.isEmpty()) {
                // 转换为 Set
                Set<GatewayFlowRule> rules = new HashSet<>(ruleList);
                GatewayRuleManager.loadRules(rules);
                log.info("从本地 JSON 文件加载限流规则成功: {} 条", rules.size());
            } else {
                log.warn("限流规则配置文件为空");
            }
        } catch (Exception e) {
            log.error("从本地 JSON 文件加载限流规则失败", e);
        }
    }
}

package com.youyu.basics.sdk.operlog;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.youyu.basics.api.operlog.OperLogLimits;

import java.util.Iterator;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 操作日志参数序列化工具。
 * <p>
 * 统一负责两件事，避免调用方各写一套：
 * <ol>
 *   <li><b>敏感字段脱敏</b>：密码、token、密钥等字段值替换为 {@code ******}，不落明文</li>
 *   <li><b>长度控制</b>：截断到 {@link OperLogLimits#PARAMS}，避免撑大请求体</li>
 * </ol>
 * 使用示例：
 * <pre>{@code
 * OperLogMessage.builder()
 *         .module("product")
 *         .operation("创建商品")
 *         .params(OperLogParams.of(Map.of("productName", "手机", "price", 3999)))
 *         .build();
 * }</pre>
 * <p>
 * <b>入参若已是 String 则原样使用（不做脱敏）</b>：调用方自行序列化时请先脱敏，
 * 或在可预见的场景优先传对象 / Map。
 */
public final class OperLogParams {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private static final String MASK = "******";

    /** 命中即脱敏的字段名（忽略大小写，包含匹配） */
    private static final Pattern SENSITIVE_KEY = Pattern.compile(
            "(?i)(password|passwd|pwd|secret|token|authorization|credential|privatekey|accesskey|idcard|idnumber|bankcard)");

    private OperLogParams() {
    }

    /**
     * 对象 → 脱敏后的 JSON 字符串。
     *
     * @param params 请求参数对象 / Map，可为 null
     * @return 脱敏并截断后的 JSON；入参为 null 时返回 null
     */
    public static String of(Object params) {
        if (params == null) {
            return null;
        }
        if (params instanceof CharSequence text) {
            return OperLogLimits.truncate(text.toString(), OperLogLimits.PARAMS);
        }
        try {
            JsonNode node = OBJECT_MAPPER.valueToTree(params);
            mask(node);
            return OperLogLimits.truncate(OBJECT_MAPPER.writeValueAsString(node), OperLogLimits.PARAMS);
        } catch (Exception e) {
            // 序列化失败不能让审计日志把业务带崩，也不能退化为 toString 泄露敏感字段
            return "<参数序列化失败>";
        }
    }

    private static void mask(JsonNode node) {
        if (node instanceof ObjectNode objectNode) {
            Iterator<Map.Entry<String, JsonNode>> fields = objectNode.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> field = fields.next();
                JsonNode value = field.getValue();
                if (value != null && !value.isNull()
                        && SENSITIVE_KEY.matcher(field.getKey()).find()) {
                    // 敏感字段无论值是字符串还是嵌套对象，整体替换，避免内部字段漏网
                    objectNode.put(field.getKey(), MASK);
                } else {
                    mask(value);
                }
            }
        } else if (node instanceof ArrayNode arrayNode) {
            arrayNode.forEach(OperLogParams::mask);
        }
    }
}

package com.youyu.ai.infrastructure.external.adapter.agent;

import com.youyu.common.util.JacksonJsonUtil;
import com.youyu.common.util.StringUtil;

import java.util.Map;
import java.util.Set;

/**
 * 工具调用入参 / 结果的脱敏白名单策略（落库 `yy_ai_tool_call` 与 SSE `tool_result` 前统一调用）。
 * <p>
 * 只登记「约定无入参、正常结果由服务端按字段白名单组装」的工具；当前只有商品事实工具：
 * <ul>
 *   <li>入参：只允许落空对象 {@code {}}（空值 / JSON null / 全空值都归一为 {@code {}}）；
 *       模型若塞入了非空参数（可能夹带用户输入）或非法 JSON，落脱敏占位；</li>
 *   <li>正常结果：白名单工具结果已由服务端输出白名单文本，仅按上限截断；未登记工具的结果一律脱敏占位；</li>
 *   <li>异常结果：不论工具是否在白名单内，框架错误详情 / 异常 message 一律不落原文，只落固定占位；</li>
 *   <li>后续接入新工具（例如订单工具）必须先把工具名登记进本类，再确认其出参不含敏感字段。</li>
 * </ul>
 */
final class ToolPayloadPolicy {

    /** 允许保留正常结果的工具名白名单（无入参 + 出参已按字段白名单组装） */
    private static final Set<String> WHITELISTED_TOOLS = Set.of(ProductFactsTool.TOOL_NAME);

    private static final String EMPTY_OBJECT = "{}";

    private static final String REDACTED_OBJECT = "{\"redacted\":true}";

    private static final String REDACTED_TEXT = "[已脱敏]";

    private static final String FAILURE_TEXT = "[工具执行失败]";

    private static final String TIMEOUT_TEXT = "[工具执行超时]";

    private static final String INVALID_ARGUMENTS_TEXT = "[工具参数无效]";

    /** 单次工具结果最大保留字符数，防止大结果撑大账本与 SSE 帧 */
    private static final int MAX_RESULT_CHARS = 2048;

    private ToolPayloadPolicy() {
    }

    /** 入参脱敏：只允许空对象原样落库，其余一律归一为 {@code {}} 或脱敏占位（非法 JSON / null 不落原文） */
    static String arguments(String toolName, String arguments) {
        if (arguments == null || arguments.isBlank()) {
            return EMPTY_OBJECT;
        }
        Map<String, Object> parsed;
        try {
            parsed = JacksonJsonUtil.toMap(arguments);
        } catch (RuntimeException e) {
            return REDACTED_OBJECT;
        }
        if (isEmptyArguments(parsed)) {
            return EMPTY_OBJECT;
        }
        // 白名单工具本身无入参：模型即使传了有效参数也不落原文；未登记工具同样脱敏
        return REDACTED_OBJECT;
    }

    /**
     * 执行前检查入参：白名单无参工具只接受空参数（null / 空串 / JSON null / 空对象 / 全空值），
     * 统一归一为 {@code {}} 再交给框架执行；其余非法参数（非法 JSON、数组、非空对象等）直接拒绝执行，
     * 避免框架在参数绑定阶段抛错并把 Jackson / 类型异常原文带进模型上下文或检查点。
     * 未登记工具保持原入参透传。
     */
    static ArgumentCheck checkArguments(String toolName, String arguments) {
        String recorded = arguments(toolName, arguments);
        if (!WHITELISTED_TOOLS.contains(toolName)) {
            return new ArgumentCheck(recorded, arguments, true);
        }
        return EMPTY_OBJECT.equals(recorded)
                ? new ArgumentCheck(EMPTY_OBJECT, EMPTY_OBJECT, true)
                : new ArgumentCheck(recorded, null, false);
    }

    /** 是否为已登记的白名单工具（当前仅无参商品事实工具） */
    static boolean isWhitelistedTool(String toolName) {
        return toolName != null && WHITELISTED_TOOLS.contains(toolName);
    }

    static String invalidArgumentsResult() {
        return INVALID_ARGUMENTS_TEXT;
    }

    /**
     * 进入模型历史 / 检查点的工具调用入参：白名单无参工具一律归一为 {@code {}}，
     * 避免模型生成的非法参数（如 bad-string / []）残留在状态里；未登记工具保持原样。
     */
    static String modelArguments(String toolName, String arguments) {
        return WHITELISTED_TOOLS.contains(toolName) ? EMPTY_OBJECT : arguments;
    }

    private static boolean isEmptyArguments(Map<String, Object> parsed) {
        // 合法 JSON 字面量 null 解析结果为 null：等价于无入参
        return parsed == null || parsed.isEmpty() || parsed.values().stream().noneMatch(ToolPayloadPolicy::hasValue);
    }

    record ArgumentCheck(String recorded, String executable, boolean valid) {
    }

    /** 正常结果脱敏：白名单工具截断后保留，未登记工具一律脱敏占位 */
    static String result(String toolName, String result) {
        if (result == null || result.isEmpty()) {
            return result;
        }
        if (!WHITELISTED_TOOLS.contains(toolName)) {
            return REDACTED_TEXT;
        }
        return StringUtil.truncate(result, MAX_RESULT_CHARS);
    }

    /**
     * 异常结果脱敏：工具抛异常 / 框架返回错误响应时，原始错误文本可能带内部地址、堆栈或依赖细节，
     * 不论工具是否在白名单内都只落固定占位（超时与普通失败区分，便于排查）。
     */
    static String failureResult(boolean timeout) {
        return timeout ? TIMEOUT_TEXT : FAILURE_TEXT;
    }

    private static boolean hasValue(Object value) {
        if (value == null) {
            return false;
        }
        if (value instanceof String text) {
            return !text.isBlank();
        }
        return true;
    }
}

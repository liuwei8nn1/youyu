package com.youyu.ai.infrastructure.external.adapter.agent;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ToolPayloadPolicyTest {

    @Test
    @DisplayName("入参白名单：空对象 / 仅空值归一为 {}，有效参数或非法 JSON 落脱敏占位")
    void argumentsAreNormalizedOrRedacted() {
        assertEquals("{}", ToolPayloadPolicy.arguments(ProductFactsTool.TOOL_NAME, null));
        assertEquals("{}", ToolPayloadPolicy.arguments(ProductFactsTool.TOOL_NAME, " "));
        assertEquals("{}", ToolPayloadPolicy.arguments(ProductFactsTool.TOOL_NAME, "{}"));
        assertEquals("{}", ToolPayloadPolicy.arguments(ProductFactsTool.TOOL_NAME, "{\"productId\":null,\"q\":\" \"}"));
        assertEquals("{\"redacted\":true}",
                ToolPayloadPolicy.arguments(ProductFactsTool.TOOL_NAME, "{\"productId\":999}"));
        assertEquals("{\"redacted\":true}", ToolPayloadPolicy.arguments("unknownTool", "{\"orderNo\":\"A1\"}"));
        assertEquals("{\"redacted\":true}", ToolPayloadPolicy.arguments(ProductFactsTool.TOOL_NAME, "not-json"));
        assertEquals("{}", ToolPayloadPolicy.arguments("unknownTool", "{\"a\":null}"));
        // 合法 JSON 字面量 null：等价于无入参，不能 NPE
        assertEquals("{}", ToolPayloadPolicy.arguments(ProductFactsTool.TOOL_NAME, "null"));
        assertEquals("{}", ToolPayloadPolicy.arguments("unknownTool", "null"));
    }

    @Test
    @DisplayName("执行前入参校验：白名单无参工具仅空参数归一为 {} 可执行，非法 JSON / 数组 / 非空对象一律拒绝")
    void checkArgumentsOnlyAllowsEmptyForWhitelistedNoArgTool() {
        ToolPayloadPolicy.ArgumentCheck ok = ToolPayloadPolicy.checkArguments(ProductFactsTool.TOOL_NAME, null);
        assertTrue(ok.valid());
        assertEquals("{}", ok.executable());
        assertEquals("{}", ok.recorded());

        ToolPayloadPolicy.ArgumentCheck okNull = ToolPayloadPolicy.checkArguments(ProductFactsTool.TOOL_NAME, "null");
        assertTrue(okNull.valid());
        assertEquals("{}", okNull.executable());

        ToolPayloadPolicy.ArgumentCheck okEmpty = ToolPayloadPolicy.checkArguments(ProductFactsTool.TOOL_NAME, "{}");
        assertTrue(okEmpty.valid());
        assertEquals("{}", okEmpty.executable());

        ToolPayloadPolicy.ArgumentCheck badString =
                ToolPayloadPolicy.checkArguments(ProductFactsTool.TOOL_NAME, "bad-string");
        assertTrue(!badString.valid());
        assertEquals(new ToolPayloadPolicy.ArgumentCheck("{\"redacted\":true}", null, false), badString);

        ToolPayloadPolicy.ArgumentCheck array = ToolPayloadPolicy.checkArguments(ProductFactsTool.TOOL_NAME, "[]");
        assertTrue(!array.valid());

        ToolPayloadPolicy.ArgumentCheck nonEmpty =
                ToolPayloadPolicy.checkArguments(ProductFactsTool.TOOL_NAME, "{\"productId\":999}");
        assertTrue(!nonEmpty.valid());

        ToolPayloadPolicy.ArgumentCheck unknown = ToolPayloadPolicy.checkArguments("unknownTool", "{\"a\":1}");
        assertTrue(unknown.valid());
        assertEquals("{\"a\":1}", unknown.executable());
        assertEquals("{\"redacted\":true}", unknown.recorded());
        assertEquals("[工具参数无效]", ToolPayloadPolicy.invalidArgumentsResult());
    }

    @Test
    @DisplayName("异常结果：任何工具的错误 / 超时详情都不落原文，只落固定占位")
    void failureResultsNeverExposeRawErrorText() {
        assertEquals("[工具执行失败]", ToolPayloadPolicy.failureResult(false));
        assertEquals("[工具执行超时]", ToolPayloadPolicy.failureResult(true));
    }

    @Test
    @DisplayName("结果白名单：登记工具结果保留并按上限截断，未登记工具一律脱敏")
    void resultsAreTruncatedForWhitelistedToolsOnly() {
        String text = "商品名称：丹东草莓\n卖点描述：产地直发";
        assertEquals(text, ToolPayloadPolicy.result(ProductFactsTool.TOOL_NAME, text));
        assertEquals("[已脱敏]", ToolPayloadPolicy.result("unknownTool", "{\"phone\":\"13800000000\"}"));
        assertEquals("[已脱敏]", ToolPayloadPolicy.result("queryOrder", "ok"));
        assertEquals(null, ToolPayloadPolicy.result(ProductFactsTool.TOOL_NAME, null));

        String longText = "卖".repeat(5000);
        String truncated = ToolPayloadPolicy.result(ProductFactsTool.TOOL_NAME, longText);
        assertTrue(truncated.length() < longText.length(), "超长结果必须截断");
    }
}

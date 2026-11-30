package com.youyu.common.enums;

import java.util.List;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * {@link TerminalType} 行为测试
 * <p>
 * 钉住三点：code 归一（不全落成 UNKNOWN）、大类展开、筛选非法值不能退化成「不过滤」。
 */
public class TerminalTypeTest {

    @Test
    public void ofIsCaseInsensitiveAndTrimmed() {
        assertEquals(TerminalType.WEB_PC, TerminalType.of(" web_pc "));
        assertEquals(TerminalType.APP_IOS, TerminalType.of("APP_IOS"));
        assertNull(TerminalType.of("WEB_PC_2"));
        assertNull(TerminalType.of(""));
        assertNull(TerminalType.of((String) null));
    }

    @Test
    public void normalizeFallsBackToUnknown() {
        assertEquals("WEB_H5", TerminalType.normalize("web_h5"));
        assertEquals("UNKNOWN", TerminalType.normalize("SOMETHING_NEW"));
        assertEquals("UNKNOWN", TerminalType.normalize(null));
    }

    @Test
    public void codesOfCategory() {
        List<String> web = TerminalType.codesOf(TerminalCategory.WEB);
        assertEquals(2, web.size());
        assertTrue(web.contains("WEB_PC"));
        assertTrue(web.contains("WEB_H5"));
        assertTrue(TerminalType.codesOf(null).isEmpty());
    }

    @Test
    public void resolveFilterAcceptsTypeAndCategory() {
        // 细类：只筛这一种
        assertEquals(List.of("WEB_H5"), TerminalType.resolveFilter("WEB_H5"));
        // 大类：展开成该大类下所有细类
        assertEquals(TerminalType.codesOf(TerminalCategory.valueOf("MINI")), TerminalType.resolveFilter("mini"));
        // 为空表示不筛选
        assertTrue(TerminalType.resolveFilter(null).isEmpty());
        // 非法值必须返回空（调用方短路成「无匹配」），不能退化成不过滤
        assertTrue(TerminalType.resolveFilter("NOT_A_TERMINAL").isEmpty());
    }

    @Test
    public void labelOfFallsBackToUnknownLabel() {
        assertEquals("电脑网页", TerminalType.labelOf("WEB_PC"));
        assertEquals(TerminalType.UNKNOWN.getLabel(), TerminalType.labelOf("???"));
    }
}

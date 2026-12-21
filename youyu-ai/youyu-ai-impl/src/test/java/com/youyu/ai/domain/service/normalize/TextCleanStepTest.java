package com.youyu.ai.domain.service.normalize;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 归一化清洗步骤单测（同包访问包级私有 Step 类）：每个步骤只验证自己的规则，围栏代码块内一律保持原样。
 */
class TextCleanStepTest {

    @Test
    @DisplayName("换行清洗：CRLF / CR 统一为 LF，行尾空白去掉")
    void newlineCleanStep() {
        String out = new NewlineCleanStep().apply("a  \r\nb\t \r\n\r\nc \rd");
        assertEquals("a\nb\n\nc\nd", out);
    }

    @Test
    @DisplayName("不可见字符：BOM / 零宽 / 软连字符删除，NBSP 与全角空格转普通空格；围栏内原样")
    void invisibleCharCleanStep() {
        InvisibleCharCleanStep step = new InvisibleCharCleanStep();
        String dirty = "\uFEFFa\u200Bb\u00ADc\u00A0d\u3000e";
        assertEquals("abc d e", step.apply(dirty));

        String fenced = "```\n" + "\u200Binside\uFEFF\n```";
        assertEquals(fenced, step.apply(fenced));
    }

    @Test
    @DisplayName("全角字符：只转结构性符号与全角字母数字，中文标点保留；围栏内原样")
    void fullWidthCharCleanStep() {
        FullWidthCharCleanStep step = new FullWidthCharCleanStep();
        String out = step.apply("＃标题ＡＢＣ１２３，中文。｜＞＜＊－＝＋");
        assertEquals("#标题ABC123，中文。|><*-=+", out);

        String fenced = "```\n＃１２３\n```";
        assertEquals(fenced, step.apply(fenced));
    }

    @Test
    @DisplayName("页码：独立成行的「第 3 页 / 12 / - 3 - / 3/10」删除；带正文的行与围栏内保留")
    void pageNumberCleanStep() {
        PageNumberCleanStep step = new PageNumberCleanStep();
        String in = "正文\n第 3 页\n12\n- 3 -\n3/10\n第二章 总则\n第 3 页 有正文\n```\n123\n```";
        assertEquals("正文\n第二章 总则\n第 3 页 有正文\n```\n123\n```", step.apply(in));
    }

    @Test
    @DisplayName("重复页眉：短行（<30 字）全文 ≥3 次删除；2 次、30 字及以上、围栏内都不删")
    void repeatedHeaderCleanStep() {
        RepeatedHeaderCleanStep step = new RepeatedHeaderCleanStep();
        String shortHeader = "公司政策页眉";
        String thirtyChars = "一二三四五六七八九十一二三四五六七八九十一二三四五六七八九十";
        assertEquals(30, thirtyChars.length());
        String in = shortHeader + "\n正文A\n" + shortHeader + "\n正文B\n" + shortHeader
                + "\n出现两次\n出现两次\n" + thirtyChars + "\n正文C\n" + thirtyChars + "\n正文D\n" + thirtyChars
                + "\n```\n" + shortHeader + "\n" + shortHeader + "\n" + shortHeader + "\n```";
        String out = step.apply(in);
        assertFalse(out.contains(shortHeader + "\n正文A"));
        assertTrue(out.contains("出现两次\n出现两次"));
        assertEquals(3, out.split(thirtyChars, -1).length - 1, "30 字的长行不按页眉删除");
        assertTrue(out.contains("```\n" + shortHeader + "\n" + shortHeader + "\n" + shortHeader + "\n```"),
                "围栏内重复行保持原样");
    }

    @Test
    @DisplayName("Markdown 行内清洗：图片丢弃、链接只留文字、HTML 标签去掉；围栏内原样")
    void markdownInlineCleanStep() {
        MarkdownInlineCleanStep step = new MarkdownInlineCleanStep();
        String out = step.apply("看图 ![图](a.png) 见 [售后说明](https://example.com) 和 <b>重点</b>");
        assertFalse(out.contains("a.png"));
        assertFalse(out.contains("https://example.com"));
        assertFalse(out.contains("<b>"));
        assertTrue(out.contains("售后说明"));
        assertTrue(out.contains("重点"));

        String fenced = "```\n![x](y.png) <b>keep</b>\n```";
        assertEquals(fenced, step.apply(fenced));
    }

    @Test
    @DisplayName("空行压缩：首尾空行去掉、连续空行压成一个，围栏内空行保持原样")
    void blankLineCleanStep() {
        BlankLineCleanStep step = new BlankLineCleanStep();
        assertEquals("A\n\nB", step.apply("\n\nA\n\n\nB\n\n"));
        String fenced = "A\n\n```\nx\n\n\ny\n```\n\nB";
        assertEquals(fenced, step.apply(fenced));
    }
}

package com.youyu.common.util;

import org.jsoup.Jsoup;
import org.jsoup.safety.Cleaner;
import org.jsoup.safety.Safelist;

/**
 * 富文本 XSS 清洗工具类（基于 jsoup 白名单）
 * <p>
 * 富文本（如商品详情、公告、评论）天生要保留 {@code <b>}/{@code <img>}/{@code <a>} 等 HTML 标签，
 * 因此不能用"过滤尖括号"这种朴素方式，而必须用<b>白名单清洗</b>：只保留允许的标签与属性，
 * 剔除 {@code <script>}、事件属性（{@code on*}）、{@code javascript:} 等危险内容。
 * <p>
 * <b>调用时机</b>：在服务端<b>存储富文本时</b>调用一次即可（读取时无需重复清洗），
 * 前端 {@code v-html} 渲染前可再用 DOMPurify 兜底。
 *
 * <pre>{@code
 * String safe = XssCleaner.clean(userInput);          // 默认白名单（基础排版，不含图片）
 * String safe = XssCleaner.cleanRelaxed(userInput);   // 宽松白名单（含图片，适用于商品详情）
 * }</pre>
 *
 * @author demo
 */
public final class XssCleaner {

    private XssCleaner() {
    }

    /**
     * 默认白名单：仅保留基础排版标签（加粗、斜体、换行、段落、列表、链接等），不含图片。
     * 链接仅允许 http/https 协议，清洗时强制 {@code rel="nofollow noopener noreferrer"}
     * （nofollow 防 SEO 操纵，noopener/noreferrer 防 target=_blank 反向标签劫持）。
     * <p>
     * 适用于评论、昵称、普通文本富文本。
     */
    private static final Safelist DEFAULT = Safelist.basic()
            .addTags("p", "hr")
            .addAttributes("a", "href", "title", "target", "rel")
            .addProtocols("a", "href", "http", "https")
            .removeProtocols("a", "href", "ftp", "mailto", "javascript")
            .addEnforcedAttribute("a", "rel", "nofollow noopener noreferrer");

    /**
     * 宽松白名单：在默认基础上放开图片、表格等富文本标签，
     * 适用于商品详情等需要展示图片的富文本。图片协议同样仅允许 http/https。
     */
    private static final Safelist RELAXED = Safelist.relaxed()
            .addAttributes("a", "title", "target", "rel")
            .addProtocols("a", "href", "http", "https")
            .removeProtocols("a", "href", "ftp", "mailto", "javascript")
            .addProtocols("img", "src", "http", "https")
            .addEnforcedAttribute("a", "rel", "nofollow noopener noreferrer");

    /**
     * 用默认白名单清洗富文本。
     *
     * @param html 原始富文本
     * @return 清洗后的安全 HTML；输入为 null/空白时原样返回
     */
    public static String clean(String html) {
        if (!StringUtil.notBlank(html)) {
            return html;
        }
        return Jsoup.clean(html, DEFAULT);
    }

    /**
     * 用宽松白名单清洗富文本（允许图片）。
     *
     * @param html 原始富文本
     * @return 清洗后的安全 HTML；输入为 null/空白时原样返回
     */
    public static String cleanRelaxed(String html) {
        if (!StringUtil.notBlank(html)) {
            return html;
        }
        return Jsoup.clean(html, RELAXED);
    }

    /**
     * 用自定义白名单清洗富文本，供特殊场景（需要额外标签/属性时）扩展。
     *
     * @param html     原始富文本
     * @param safelist 自定义白名单
     * @return 清洗后的安全 HTML
     */
    public static String clean(String html, Safelist safelist) {
        if (!StringUtil.notBlank(html)) {
            return html;
        }
        if (safelist == null) {
            return clean(html);
        }
        return Jsoup.clean(html, safelist);
    }

    /**
     * 判断一段富文本是否含白名单之外的危险内容（{@code <script>}、{@code on*} 事件属性、
     * {@code javascript:} 协议等）。
     * <p>
     * 判定依据是 {@link Cleaner#isValid(org.jsoup.nodes.Document)}：输入中的所有标签/属性/协议
     * 都在白名单内即为干净。与"清洗前后字符串是否相等"不同，本方法不受强制属性
     * （如 {@code rel="nofollow"}）和属性顺序规范化的影响，不会把合法链接误判为危险内容。
     *
     * @param html 原始富文本
     * @return true=含危险内容
     */
    public static boolean isDirty(String html) {
        return isDirty(html, DEFAULT);
    }

    /**
     * 判断一段富文本在用「宽松白名单（含图片）」判定时是否含危险内容。
     * <p>
     * 与 {@link #isDirty(String)} 的区别仅在白名单：本方法允许 {@code <img>} 等富文本标签，
     * 适用于需要展示图片的富文本字段（如商品详情）。
     *
     * @param html 原始富文本
     * @return true=含危险内容
     */
    public static boolean isDirtyRelaxed(String html) {
        return isDirty(html, RELAXED);
    }

    private static boolean isDirty(String html, Safelist safelist) {
        if (!StringUtil.notBlank(html)) {
            return false;
        }
        return !new Cleaner(safelist).isValid(Jsoup.parse(html));
    }
}

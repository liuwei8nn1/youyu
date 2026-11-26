package com.youyu.basics.interfaces.file;

/**
 * 下载端点的单段 {@code Range} 解析结果。
 * <p>
 * <b>为什么需要</b>：{@code <video>} / {@code <audio>} 播放、以及下载器的断点续传，
 * 都依赖 {@code 206 Partial Content}。没有 Range 支持时，浏览器会把 mp4 整段拉完才能播，
 * 拖动进度条直接失效 —— 而 mp4 本来就在上传白名单里。
 * <p>
 * <b>为什么只支持单段</b>：多段（{@code bytes=0-99,200-299}）需要拼 {@code multipart/byteranges}
 * 响应体，收益极低（几乎没有浏览器为播放器发多段请求），这里按 RFC 7233 允许的方式
 * 「忽略 Range，回整个文件」处理，而不是报错。
 * <p>
 * 解析结果是纯值对象：HTTP 语义只留在接口层，应用层与存储层只接收「从哪读到哪」。
 */
public final class ByteRange {

    /** 起始偏移（含） */
    private final long start;

    /** 结束偏移（含） */
    private final long end;

    /** 是否可满足；{@code start} 超出文件长度时为 {@code false}（应答 416） */
    private final boolean satisfiable;

    private ByteRange(long start, long end, boolean satisfiable) {
        this.start = start;
        this.end = end;
        this.satisfiable = satisfiable;
    }

    public long start() {
        return start;
    }

    public long end() {
        return end;
    }

    public boolean satisfiable() {
        return satisfiable;
    }

    /** 本次要写的字节数（闭区间，所以 +1）。 */
    public long length() {
        return end - start + 1;
    }

    /**
     * 解析 {@code Range} 请求头。
     * <p>
     * 返回 {@code null} 表示<b>不使用 Range</b>，按整文件 200 返回。以下情况都归到这里：
     * <ul>
     *   <li>没有 Range 头；</li>
     *   <li>文件长度未知（{@code total <= 0}），无法判断范围是否越界；</li>
     *   <li>语法非法 / 单位不是 {@code bytes} / 多段范围 —— RFC 7233 允许直接忽略。</li>
     * </ul>
     * 只有「语法合法但起点超出文件长度」才返回不可满足，由调用方应答 416。
     *
     * @param header Range 头原文，可为 null
     * @param total  文件总长度（字节）
     */
    public static ByteRange parse(String header, long total) {
        if (header == null || total <= 0) {
            return null;
        }
        String value = header.trim();
        if (!value.regionMatches(true, 0, "bytes=", 0, 6)) {
            return null;
        }
        String spec = value.substring(6).trim();
        // 多段范围（含逗号）不支持：整体返回，语义上等价于"忽略该头"
        if (spec.isEmpty() || spec.indexOf(',') >= 0) {
            return null;
        }
        int dash = spec.indexOf('-');
        if (dash < 0) {
            return null;
        }
        String startText = spec.substring(0, dash).trim();
        String endText = spec.substring(dash + 1).trim();
        try {
            if (startText.isEmpty()) {
                // 后缀范围 bytes=-N：取最后 N 字节
                if (endText.isEmpty()) {
                    return null;
                }
                long suffix = Long.parseLong(endText);
                if (suffix <= 0) {
                    return unsatisfiable();
                }
                return new ByteRange(Math.max(0, total - suffix), total - 1, true);
            }
            long start = Long.parseLong(startText);
            if (start < 0) {
                return null;
            }
            if (start >= total) {
                // 语法合法但越界 → 416（与"忽略"区分开，客户端据此知道文件变短了）
                return unsatisfiable();
            }
            // 末尾省略（bytes=100-）表示到文件结尾；end 超过长度时按长度截断
            long end = endText.isEmpty() ? total - 1 : Long.parseLong(endText);
            if (end < start) {
                return null;
            }
            return new ByteRange(start, Math.min(end, total - 1), true);
        } catch (NumberFormatException e) {
            // 数值溢出/非数字：当作非法头忽略，不因为一个畸形 Range 让下载失败
            return null;
        }
    }

    private static ByteRange unsatisfiable() {
        return new ByteRange(0, 0, false);
    }
}

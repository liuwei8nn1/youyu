package com.youyu.basics.domain.file;

/**
 * 文件状态。
 * <p>
 * 两态模型，取代了此前"槽位藏在上传令牌里"的做法：
 * <ul>
 *   <li>{@link #PENDING}：presign 时落库，文件可能还没上传、或已上传到临时区但未确认；</li>
 *   <li>{@link #PUBLISHED}：confirm 校验通过、已移入正式目录，此时内容才真正不可变。</li>
 * </ul>
 * 只有 PUBLISHED 会被业务侧读到（仓储默认按此过滤），PENDING 仅上传链路可见。
 */
public final class FileState {

    /** 待确认：presign 已落库，尚未完成校验发布 */
    public static final String PENDING = "PENDING";

    /** 已发布：校验通过，可被业务引用 */
    public static final String PUBLISHED = "PUBLISHED";

    private FileState() {
    }
}

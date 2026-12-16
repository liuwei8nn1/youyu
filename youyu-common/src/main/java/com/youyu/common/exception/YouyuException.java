package com.youyu.common.exception;

/**
 * 全仓库业务失败异常的根。
 * <p>
 * 旧的 {@code DomainException} / {@code ValidateException} / {@code ErrorMessageException} 三套模型
 * 表达的是同一件事（「这次请求失败了，原因在 spec 里」），却各自带一套构造、一套 handler 分支、
 * 一套指标口径。合并成一个根 + 三个语义子类后，「失败长什么样」只有一个答案。
 * <p>
 * {@link #getMessage()} 返回的是<b>已经按当前 Locale 渲染好的文案</b>：本地码在构造时查字典
 * （缺失会返回 key 并上报），下游 / 第三方原文直接放进来。出口只负责写响应，不再翻译。
 */
public abstract class YouyuException extends RuntimeException {

    private final ErrorSpec spec;

    protected YouyuException(ErrorSpec spec) {
        super(spec.message());
        this.spec = spec;
    }

    protected YouyuException(ErrorSpec spec, Throwable cause) {
        super(spec.message(), cause);
        this.spec = spec;
    }

    public final ErrorSpec spec() {
        return spec;
    }

    public final Fault fault() {
        return spec.fault();
    }

    /** 出口要写的 HTTP 状态：由码表声明（默认跟随 {@link #fault()}） */
    public final int httpStatus() {
        return spec.httpStatus();
    }

    public final String code() {
        return spec.code();
    }
}

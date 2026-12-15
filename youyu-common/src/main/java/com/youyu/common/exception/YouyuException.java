package com.youyu.common.exception;

/**
 * 全仓库业务失败异常的根。
 * <p>
 * 旧的 {@code DomainException} / {@code ValidateException} / {@code ErrorMessageException} 三套模型
 * 表达的是同一件事（「这次请求失败了，原因在 spec 里」），却各自带一套构造、一套 handler 分支、
 * 一套指标口径。合并成一个根 + 三个语义子类后，「失败长什么样」只有一个答案。
 * <p>
 * {@link #getMessage()} 返回的是 <b>msgKey</b> 而不是文案：日志里因此是稳定可聚合的 key，
 * 也避免了在错误线程（MQ / {@code @Scheduled}）用错误的 {@code Locale} 提前翻译。
 * 需要给用户看的文案一律在出口处 {@code I18N.resolve(...)}。
 */
public abstract class YouyuException extends RuntimeException {

    private final ErrorSpec spec;

    protected YouyuException(ErrorSpec spec) {
        super(spec.msgKey());
        this.spec = spec;
    }

    protected YouyuException(ErrorSpec spec, Throwable cause) {
        super(spec.msgKey(), cause);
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

    public final String msgKey() {
        return spec.msgKey();
    }

    public final Object[] args() {
        return spec.args();
    }
}

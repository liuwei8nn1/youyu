package com.youyu.framework.context;

import java.util.function.Supplier;

import com.youyu.common.context.UserInfo;

/**
 * 平台商户作用域上下文
 * <p>
 * <b>要解决的问题</b>：{@code MerchantScopedRepositoryImpl#scope()} 依据
 * {@code UserContextHolder.getMerchantId()} 决定是否追加 {@code merchant_id} 条件。
 * 但「拿不到 merchantId」有两种完全不同的含义：
 * <ul>
 *   <li><b>平台员工</b>（{@code merchant_id IS NULL}）—— 本来就该看全量，是有意的</li>
 *   <li><b>没有用户上下文</b>（MQ 消费线程、{@code @Scheduled} 线程、Feign 被调端）——
 *       此时 {@code UserContextHolder} 是 {@link UserInfo#EMPTY}，框架无从判断操作者是谁</li>
 * </ul>
 * 原实现对这两种情况一视同仁地「静默放行」，于是第二种变成了隐式越权：
 * 任何忘了带上下文的异步入口，都会自动获得全表可见性，且没有任何日志痕迹。
 * <p>
 * <b>本类的做法</b>：让第二种情况必须<b>显式声明</b>。
 * 异步入口用 {@link #runAsPlatform(Runnable)} 包一层，表明「这是一次平台级全量操作」；
 * 没包就走到 {@code scope()} 时直接抛异常（fail closed），而不是悄悄放行。
 * 这样「无上下文」不再是一个能悄悄通过的默认状态。
 * <p>
 * <b>不是 ThreadLocal 泄漏风险</b>：{@code runAsPlatform} 在 finally 中强制 remove，
 * 线程复用（线程池场景）不会残留平台标记。
 * <p>
 * <b>不能用在哪</b>：不允许用它包裹「替某个商户执行」的操作 —— 那种场景应该
 * 显式带上目标 {@code merchantId} 参数，而不是声明平台身份，否则等于放弃数据边界。
 *
 * @author LiuWei
 * @since 2026/9/28
 */
public final class MerchantContextHolder {

    /**
     * 标记当前线程处于「平台全量作用域」。
     * <p>
     * 用 {@code Boolean} 而非 {@code ThreadLocal<Boolean>} 的初始值语义，
     * 便于区分「显式声明为 true」与「未声明」。
     */
    private static final ThreadLocal<Boolean> PLATFORM_SCOPE = new ThreadLocal<>();

    private MerchantContextHolder() {
    }

    /**
     * 以平台身份执行一段逻辑（可见全部商户数据）
     * <p>
     * 典型用途：MQ 消费者处理订单超时、库存回滚等与具体商户无关的系统级任务。
     * <p>
     * <b>异常安全</b>：无论 action 正常返回还是抛异常，平台标记都会在 finally 中清除。
     *
     * @param action 待执行逻辑
     * @throws IllegalStateException 已在平台作用域内嵌套调用时（避免标记无法正确恢复）
     */
    public static void runAsPlatform(final Runnable action) {
        if (isPlatformScope()) {
            throw new IllegalStateException(
                    "平台作用域不支持嵌套调用。同一线程内已处于 runAsPlatform 中，"
                            + "请去掉外层多余的 runAsPlatform 包装。");
        }
        PLATFORM_SCOPE.set(Boolean.TRUE);
        try {
            action.run();
        } finally {
            PLATFORM_SCOPE.remove();
        }
    }

    /**
     * 以平台身份执行一段逻辑并返回结果
     *
     * @param supplier 待执行逻辑
     * @param <T>      返回值类型
     * @return action 的返回值
     */
    public static <T> T callAsPlatform(final Supplier<T> supplier) {
        if (isPlatformScope()) {
            throw new IllegalStateException(
                    "平台作用域不支持嵌套调用。同一线程内已处于 runAsPlatform 中，"
                            + "请去掉外层多余的 runAsPlatform 包装。");
        }
        PLATFORM_SCOPE.set(Boolean.TRUE);
        try {
            return supplier.get();
        } finally {
            PLATFORM_SCOPE.remove();
        }
    }

    /**
     * 当前线程是否处于平台全量作用域
     */
    public static boolean isPlatformScope() {
        return Boolean.TRUE.equals(PLATFORM_SCOPE.get());
    }

    /**
     * 清除平台作用域标记（仅供容器清理等特殊场景使用，正常路径由 runAsPlatform 的 finally 保证）
     */
    public static void clear() {
        PLATFORM_SCOPE.remove();
    }
}

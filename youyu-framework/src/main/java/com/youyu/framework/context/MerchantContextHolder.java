package com.youyu.framework.context;

import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;

/**
 * 商户作用域上下文
 * <p>
 * <b>要解决的问题</b>：{@code MerchantScopedRepositoryImpl#scope()} 依据「当前商户」决定是否追加
 * {@code merchant_id} 条件。但「拿不到 merchantId」有两种完全不同的含义：
 * <ul>
 *   <li><b>平台员工</b>（{@code merchant_id = 0}）—— 本来就该看全量，是有意的</li>
 *   <li><b>没有商户归属</b>（C 端顾客、MQ 消费线程、{@code @Scheduled} 线程、Feign 被调端）——
 *       框架无从判断操作者是谁</li>
 * </ul>
 * 原实现对这两种情况一视同仁地「静默放行」，于是第二种变成了隐式越权：
 * 任何忘了带上下文的异步入口，都会自动获得全表可见性，且没有任何日志痕迹。
 * <p>
 * <b>本类维护两个来源，语义不同</b>：
 * <ol>
 *   <li>{@link #setMerchantId}：<b>登录态同步</b>进来的商户号（请求入口
 *       {@code UserContextUtils.extractAndSet} / 导出线程写入）。它只回答「这个请求属于哪个商户」，
 *       不代表调用方声明过作用域。</li>
 *   <li>{@link #runAsPlatform} / {@link #runAsMerchant}：<b>显式声明</b>的作用域。
 *       异步入口必须显式声明；声明值优先于登录态商户号。</li>
 * </ol>
 * 两个来源都拿不到时，{@link #currentMerchantId()} 返回 null，仓储直接抛异常（fail closed），
 * 而不是悄悄放行。
 * <p>
 * <b>为什么两个来源要分开存</b>：合成一个 ThreadLocal 后，「登录过」会被当成「已声明作用域」，
 * 于是登录请求里再包一层 {@code runAsPlatform}（例如顾客下单时按 productId 做跨商户的公开查询）
 * 就会被误判成嵌套声明。分开后 {@code hasScope()} 只反映显式声明，语义与异常文案才对得上。
 * <p>
 * <b>为什么不看 {@code UserInfo}</b>：登录态是认证层的事，商户归属是数据边界的事。
 * 本类不读 {@code UserContextHolder}，{@code runAsMerchant} 也不必伪造 {@code UserInfo}
 * （伪造会连带改掉操作人、sid、用户类型，审计日志会记错人）。
 * <p>
 * <b>没有 ThreadLocal 泄漏风险</b>：作用域在 finally 中强制清除，线程池复用不会残留。
 * <p>
 * <b>不支持嵌套</b>：同一线程内再声明会破坏外层标记的恢复，直接抛异常。
 * 需要「商户作用域里再按 id 做一次无边界查询」的场景，请用仓储提供的显式无边界方法
 * （如 {@code findByIdIgnoreScope}），不要嵌套作用域。
 *
 * @author LiuWei
 * @since 2026/9/28
 */
public final class MerchantContextHolder {

    /** 平台商户ID（平台自身是 0 号特殊商户） */
    public static final long PLATFORM_MERCHANT_ID = 0L;

    /**
     * 显式声明的作用域：{@code null} = 未声明；{@code 0} = 平台；{@code >0} = 指定商户。
     * <p>
     * 只有 {@link #runAsPlatform} / {@link #runAsMerchant} 会写它，{@link #hasScope()} 只看它。
     */
    private static final ThreadLocal<Long> DECLARED_SCOPE = new ThreadLocal<>();

    /**
     * 登录态同步进来的商户号：{@code null} = 顾客/未登录；{@code 0} = 平台员工；{@code >0} = 商户员工。
     * <p>
     * 不参与「是否声明过作用域」的判断，也绝不代表调用方主动跳过边界。
     */
    private static final ThreadLocal<Long> LOGIN_MERCHANT = new ThreadLocal<>();

    private MerchantContextHolder() {
    }

    /**
     * 同步登录用户的商户号（由请求入口调用）
     * <p>
     * 顾客传 {@code null}（不属于任何商户）；平台员工传 0。
     * <b>这是「登录态」而不是「作用域声明」</b>：它不会让 {@link #hasScope()} 变 true，
     * 也不会阻止同一线程里再用 {@code runAsPlatform} 做跨商户的公开查询。
     *
     * @param merchantId 商户ID，可为 null
     */
    public static void setMerchantId(@Nullable Long merchantId) {
        if (merchantId == null) {
            LOGIN_MERCHANT.remove();
        } else {
            LOGIN_MERCHANT.set(merchantId);
        }
    }

    /**
     * 只取登录态同步进来的商户号，不含 {@code runAs*} 的显式作用域。
     * <p>
     * 线程池上下文透传只能复制这个值：显式作用域属于调用方主动声明的边界，
     * 跨线程自动继承会把「平台身份」或「某商户身份」放大到异步任务里。
     *
     * @return 商户ID；0 表示平台员工；null 表示顾客/未登录/未设置
     */
    @Nullable
    public static Long getLoginMerchantId() {
        return LOGIN_MERCHANT.get();
    }

    /**
     * 当前生效的商户ID
     * <p>
     * 优先取显式声明（{@link #runAsMerchant} / {@link #runAsPlatform}），其次取登录态商户号。
     *
     * @return 商户ID；0 表示平台；null 表示没有商户归属（顾客）或完全没有上下文
     */
    @Nullable
    public static Long currentMerchantId() {
        final Long declared = DECLARED_SCOPE.get();
        return declared != null ? declared : LOGIN_MERCHANT.get();
    }

    /**
     * 当前线程是否显式声明过作用域（平台或某个商户）
     * <p>
     * 只反映 {@code runAs*}；登录态同步的商户号不算声明。
     */
    public static boolean hasScope() {
        return DECLARED_SCOPE.get() != null;
    }

    /**
     * 当前线程是否处于平台全量作用域
     */
    public static boolean isPlatformScope() {
        final Long declared = DECLARED_SCOPE.get();
        return declared != null && declared == PLATFORM_MERCHANT_ID;
    }

    /**
     * 以平台身份执行一段逻辑（可见全部商户数据）
     * <p>
     * 典型用途：库存回补、按 id 的系统级查询、C 端按业务键做的跨商户公开查询等。
     * 登录请求内也可以调用：声明值优先于登录态商户号。
     *
     * @param action 待执行逻辑
     * @throws IllegalStateException 同一线程内重复声明作用域时
     */
    public static void runAsPlatform(final Runnable action) {
        runAsMerchant(PLATFORM_MERCHANT_ID, action);
    }

    /**
     * 以平台身份执行一段逻辑并返回结果
     */
    public static <T> T callAsPlatform(final Supplier<T> supplier) {
        return callAsMerchant(PLATFORM_MERCHANT_ID, supplier);
    }

    /**
     * 代表某个商户执行一段逻辑
     * <p>
     * 仓储会自动追加 {@code merchant_id = ?}，<b>数据边界仍然有效</b>——
     * 比声明平台身份更安全。MQ 消息里带着商户号时优先用它。
     *
     * @param merchantId 目标商户ID
     * @param action     待执行逻辑
     */
    public static void runAsMerchant(final Long merchantId, final Runnable action) {
        enter(merchantId);
        try {
            action.run();
        } finally {
            exit();
        }
    }

    /**
     * 代表某个商户执行一段逻辑并返回结果
     */
    public static <T> T callAsMerchant(final Long merchantId, final Supplier<T> supplier) {
        enter(merchantId);
        try {
            return supplier.get();
        } finally {
            exit();
        }
    }

    /**
     * 清除本线程的全部上下文（登录态商户号 + 作用域声明）
     * <p>
     * 仅供容器清理（请求结束）等特殊场景使用，作用域本身由 finally 保证清除。
     */
    public static void clear() {
        DECLARED_SCOPE.remove();
        LOGIN_MERCHANT.remove();
    }

    private static void enter(final Long merchantId) {
        if (merchantId == null) {
            throw new IllegalArgumentException("声明商户作用域时 merchantId 不能为空");
        }
        if (hasScope()) {
            throw new IllegalStateException(
                    "不支持嵌套声明作用域（runAsPlatform / runAsMerchant）。同一线程内已处于作用域中，"
                            + "请去掉外层多余的包装；若只是需要在商户作用域里按 id 做一次无边界查询，"
                            + "请用仓储提供的 findByIdIgnoreScope 之类方法。");
        }
        DECLARED_SCOPE.set(merchantId);
    }

    private static void exit() {
        DECLARED_SCOPE.remove();
    }
}

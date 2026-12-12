package com.youyu.framework.context;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;

/**
 * 商户作用域上下文
 * <p>
 * <b>要解决的问题</b>：{@code MerchantTenantLineHandler} 依据「当前商户」决定给 SQL 追加哪个
 * {@code merchant_id}。它只认商户号，不认调用方的意图：
 * <ul>
 *   <li><b>平台员工</b>（{@code merchant_id = 0}）—— {@code 0} 是 {@code yy_merchant} 里的「平台」行，
 *       是<b>平台自营这一个商户</b>（有自己的部门、岗位、员工，也能上自己的商品），
 *       不是「超级权限」：它能看到的只是自己的数据；</li>
 *   <li><b>没有商户归属</b>（C 端顾客、MQ 消费线程、{@code @Scheduled} 线程、Feign 被调端）——
 *       框架无从判断操作者是谁</li>
 * </ul>
 * 没有商户归属的线程访问租户表时，插件直接抛异常（fail closed）——静默放行等于让漏加上下文的入口
 * 获得全表可见性，而且没有任何日志痕迹。<b>要跨商户看数据必须显式声明</b>，见下文的两个入口。
 * <p>
 * <b>本类维护两个来源，语义不同</b>：
 * <ol>
 *   <li>{@link #setMerchantId}：<b>登录态同步</b>进来的商户号（唯一写入点是请求入口
 *       {@code UserContextUtils.extractAndSet}，值就是 {@code UserInfo.merchantId}）。
 *       它只回答「这个请求属于哪个商户」，不代表调用方声明过作用域。</li>
 *   <li>{@link #runWithoutTenantScope} / {@link #runAsMerchant}：<b>显式声明</b>的作用域。
 *       异步入口必须显式声明；声明值优先于登录态商户号。</li>
 * </ol>
 * 两个来源都拿不到时，{@link #currentMerchantId()} 返回 null，租户插件直接抛异常（fail closed），
 * 而不是悄悄放行。
 * <p>
 * <b>跨商户的两个入口（都要写出来，没有隐式全量）</b>：
 * <ul>
 *   <li>{@link #runAsMerchant} / {@link #callAsMerchant}：代表某个商户执行，边界仍然有效 —— 首选。
 *       平台后台「看某个商户的业务数据」也走这里：入参带 {@code merchantId}，Service 内声明作用域；</li>
 *   <li>{@link #runWithoutTenantScope} / {@link #callWithoutTenantScope}：真的要看全部商户
 *       （跨商户总览、系统级任务），少数场景，Code Review 要问「为什么可以不加条件」。</li>
 * </ul>
 * <b>边界只有一处来源</b>：登录身份的 {@code merchantId}。跨商户一律写进接口入参 + 显式声明作用域，
 * 请求入口不改变边界 —— 这样权限层（菜单/权限码）、数据层（{@code merchant_id} 条件）、审计三者才对得上。
 * <p>
 * <b>为什么两个来源要分开存</b>：合成一个 ThreadLocal 后，「登录过」会被当成「已声明作用域」，
 * 于是登录请求里再包一层 {@code runWithoutTenantScope}（例如顾客下单时按 productId 做跨商户的公开查询）
 * 就会被误判成嵌套声明。分开后 {@code hasScope()} 只反映显式声明，语义与异常文案才对得上。
 * <p>
 * <b>为什么不看 {@code UserInfo}</b>：登录态是认证层的事，商户归属是数据边界的事。
 * 本类不读 {@code UserContextHolder}，{@code runAsMerchant} 也不必伪造 {@code UserInfo}
 * （伪造会连带改掉操作人、sid、用户类型，审计日志会记错人）。
 * <p>
 * <b>没有 ThreadLocal 泄漏风险</b>：作用域在 finally 中强制清除，线程池复用不会残留。
 * <p>
 * <b>不支持横向声明</b>：已处于商户 A 的声明作用域时，再声明另一个商户会破坏边界，直接抛异常
 * （声明同一个商户属于幂等嵌套，允许）。<b>允许收窄</b>：跨商户作用域里可以再声明某个商户
 * （如系统级流程里代表某商户落库），退出后自动恢复跨商户。
 * 需要「商户作用域里再按 id 做一次无边界查询」请用 {@code MerchantScopeIgnore.call(...)} 这种 SQL 级豁免，
 * 不要用声明作用域。
 *
 * @author LiuWei
 * @since 2026/9/28
 */
public final class MerchantContextHolder {

    /**
     * 平台自营商户的 ID（{@code yy_merchant} 里 id=0 的「平台」行）
     * <p>
     * <b>它是一个普通商户号，不是特权值</b>：用它查租户表，得到的就是平台自营那部分数据。
     * 想看全部商户的数据必须走显式声明（{@code runWithoutTenantScope} 等）。
     */
    public static final long PLATFORM_MERCHANT_ID = 0L;

    /**
     * 显式声明的作用域栈：空 = 未声明；栈顶 {@code 0} = 平台（不加条件、看全量）；{@code >0} = 指定商户。
     * <p>
     * 只有 {@link #runAsMerchant} 会写它，{@link #hasScope()} 只看它。
     * 用栈是为了让「跨商户 → 某商户」这种收窄嵌套能正确恢复外层状态。
     * <p>
     * <b>栈里只放真实商户号（{@code >=0}），不放「跨商户」这种特殊值</b>：
     * 0 已经是平台自营这个商户（{@code yy_merchant} 的 id=0），再拿 0 表示「跨商户」
     * 就会出现「声明跨商户却只查了平台自己的数据」这种静默错误。
     */
    private static final ThreadLocal<Deque<Long>> DECLARED_SCOPES = new ThreadLocal<>();

    /**
     * 跨商户视角的嵌套计数（{@code >0} = 当前处于「不加商户条件」的显式声明里）
     * <p>
     * 与 {@link #DECLARED_SCOPES} 分开存：跨商户没有「当前商户」这个概念，
     * {@link #currentMerchantId()} 在它生效时返回 null，由插件/填充器统一按「没有归属」处理。
     */
    private static final ThreadLocal<Integer> CROSS_MERCHANT_DEPTH = new ThreadLocal<>();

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
     * 也不会阻止同一线程里再用 {@code runWithoutTenantScope} 做跨商户的公开查询。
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
     * 取值顺序：显式声明的商户（{@link #runAsMerchant}）→ 跨商户视角（返回 null）→ 登录态商户号。
     *
     * @return 商户ID；0 表示平台自营；null 表示跨商户视角、没有商户归属（顾客）或完全没有上下文
     */
    @Nullable
    public static Long currentMerchantId() {
        final Long declared = peekDeclaredScope();
        if (declared != null) {
            return declared;
        }
        if (isCrossMerchant()) {
            return null;
        }
        return LOGIN_MERCHANT.get();
    }

    /**
     * 当前线程是否处于「跨商户」显式声明（不加 {@code merchant_id} 条件）
     * <p>
     * 栈里有具体商户时以更窄的商户为准：跨商户里再声明某商户，看到的是该商户的数据。
     */
    public static boolean isCrossMerchant() {
        final Integer depth = CROSS_MERCHANT_DEPTH.get();
        return depth != null && depth > 0 && peekDeclaredScope() == null;
    }

    /**
     * 当前线程是否显式声明过作用域（某个商户或跨商户）
     * <p>
     * 只反映显式声明；登录态同步的商户号不算声明。
     */
    public static boolean hasScope() {
        final Integer depth = CROSS_MERCHANT_DEPTH.get();
        return peekDeclaredScope() != null || (depth != null && depth > 0);
    }

    /**
     * 当前生效的商户边界是不是平台自营（{@code 0}）
     * <p>
     * 取的是「有效边界」而不是「声明栈」：平台员工没声明作用域时也属于平台自营，
     * 在 {@code runAsMerchant} 里声明商户 3 之后就不再是（此时边界是 3）。
     */
    public static boolean isPlatformMerchant() {
        final Long current = currentMerchantId();
        return current != null && current == PLATFORM_MERCHANT_ID;
    }

    /**
     * 跨商户执行一段逻辑：<b>不加 {@code merchant_id} 条件，能看到全部商户的数据</b>
     * <p>
     * 典型用途：跨商户总览/报表、库存按 productId 回补、按主键做系统级查询等 ——
     * <b>都是少数场景，写出来就是给 Code Review 看的</b>。
     * <p>
     * 选哪个入口：
     * <ul>
     *   <li>知道代表哪个商户 → {@link #runAsMerchant}，边界仍然有效；</li>
     *   <li>只有一条语句要跨商户 → {@code MerchantScopeIgnore.call(...)}，不要放大整段代码；</li>
     *   <li>以上都不成立、确实要看全部 → 才用它。</li>
     * </ul>
     * <b>注意语义</b>：这是「不加条件」，不是「只查 {@code merchant_id = 0}」；
     * 平台自营（0）走正常边界即可，不需要本方法。
     *
     * @param action 待执行逻辑
     * @throws IllegalStateException 当前已声明为某个商户时（禁止放大）
     */
    public static void runWithoutTenantScope(final Runnable action) {
        enterCrossMerchant();
        try {
            action.run();
        } finally {
            exitCrossMerchant();
        }
    }

    /**
     * 跨商户执行一段逻辑并返回结果
     *
     * @see #runWithoutTenantScope(Runnable)
     */
    public static <T> T callWithoutTenantScope(final Supplier<T> supplier) {
        enterCrossMerchant();
        try {
            return supplier.get();
        } finally {
            exitCrossMerchant();
        }
    }

    /**
     * 代表某个商户执行一段逻辑
     * <p>
     * 租户插件会自动追加 {@code merchant_id = ?}，<b>数据边界仍然有效</b>——
     * 比声明平台身份更安全。MQ 消息里带着商户号时优先用它。
     * <p>
     * 允许嵌套，但只许收窄：已处于某个商户的作用域时，只能再次声明同一个商户；
     * 声明另一个商户会抛异常。
     *
     * @param merchantId 目标商户ID
     * @param action     待执行逻辑
     * @throws IllegalArgumentException {@code merchantId} 为 null 时
     * @throws IllegalStateException    在当前商户作用域里声明另一个商户时
     */
    public static void runAsMerchant(final Long merchantId, final Runnable action) {
        pushScope(merchantId);
        try {
            action.run();
        } finally {
            popScope();
        }
    }

    /**
     * 代表某个商户执行一段逻辑并返回结果
     */
    public static <T> T callAsMerchant(final Long merchantId, final Supplier<T> supplier) {
        pushScope(merchantId);
        try {
            return supplier.get();
        } finally {
            popScope();
        }
    }

    /**
     * 清除本线程的全部上下文（登录态商户号 + 作用域声明）
     * <p>
     * 仅供容器清理（请求结束）等特殊场景使用，作用域本身由 finally 保证清除。
     */
    public static void clear() {
        DECLARED_SCOPES.remove();
        CROSS_MERCHANT_DEPTH.remove();
        LOGIN_MERCHANT.remove();
    }

    /**
     * 进入一个商户作用域（<b>必须配 {@link #popScope()}，用 try/finally 包住</b>）
     * <p>
     * 只给本类的 {@code runAs*} / {@code callAs*} 用，业务代码不直接调用：
     * 手工配对 enter/exit 很容易漏掉 finally，作用域就会漏到线程池的下一个任务里。
     * <p>
     * 只许收窄：已在商户 A 的作用域里，只能再声明 A；在跨商户作用域里声明任意商户都是收窄，允许。
     *
     * @param merchantId 目标商户ID，不能为 null
     * @throws IllegalArgumentException merchantId 为 null 时
     * @throws IllegalStateException    当前已处于另一个商户的作用域时
     */
    private static void pushScope(final Long merchantId) {
        if (merchantId == null) {
            throw new IllegalArgumentException("声明商户作用域时 merchantId 不能为空");
        }
        final Deque<Long> scopes = declaredScopes();
        final Long outer = scopes.peek();
        // 只许收窄：外层是某个商户时，内层只能是同一个商户；换商户或换成跨商户都属于放大边界
        if (outer != null && !outer.equals(merchantId)) {
            throw new IllegalStateException(
                    "已处于商户 " + outer + " 的声明作用域，不能再声明商户 " + merchantId
                            + "。若只是需要按 id 做一次跨商户查询，请用 MerchantScopeIgnore.call(...) 这种 SQL 级豁免。");
        }
        scopes.push(merchantId);
    }

    /**
     * 退出最近一次 {@link #pushScope} 进入的作用域
     * <p>
     * 没有可退出的作用域时静默返回（清理路径不该再抛异常）。
     */
    private static void popScope() {
        final Deque<Long> scopes = DECLARED_SCOPES.get();
        if (scopes == null) {
            return;
        }
        scopes.poll();
        if (scopes.isEmpty()) {
            DECLARED_SCOPES.remove();
        }
    }

    /**
     * 进入「跨商户」作用域（不加 {@code merchant_id} 条件）
     * <p>
     * 只许收窄：已声明了某个商户时再进跨商户等于放大边界，直接抛。
     */
    private static void enterCrossMerchant() {
        final Long outer = peekDeclaredScope();
        if (outer != null) {
            throw new IllegalStateException(
                    "已处于商户 " + outer + " 的声明作用域，不能再声明跨商户（会失去商户边界）。"
                            + "若只是需要按 id 做一次跨商户查询，请用 MerchantScopeIgnore.call(...) 这种 SQL 级豁免。");
        }
        final Integer depth = CROSS_MERCHANT_DEPTH.get();
        CROSS_MERCHANT_DEPTH.set(depth == null ? 1 : depth + 1);
    }

    private static void exitCrossMerchant() {
        final Integer depth = CROSS_MERCHANT_DEPTH.get();
        if (depth == null) {
            return;
        }
        if (depth <= 1) {
            CROSS_MERCHANT_DEPTH.remove();
        } else {
            CROSS_MERCHANT_DEPTH.set(depth - 1);
        }
    }

    @Nullable
    private static Long peekDeclaredScope() {
        final Deque<Long> scopes = DECLARED_SCOPES.get();
        return scopes == null || scopes.isEmpty() ? null : scopes.peek();
    }

    private static Deque<Long> declaredScopes() {
        Deque<Long> scopes = DECLARED_SCOPES.get();
        if (scopes == null) {
            scopes = new ArrayDeque<>(4);
            DECLARED_SCOPES.set(scopes);
        }
        return scopes;
    }
}

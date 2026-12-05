package com.youyu.framework.datasource.mybatis;

import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.i18n.I18N;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.apache.ibatis.binding.MapperMethod;
import org.jspecify.annotations.Nullable;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.enums.SqlMethod;
import com.baomidou.mybatisplus.core.toolkit.Constants;
import com.baomidou.mybatisplus.extension.service.IService;
import com.baomidou.mybatisplus.extension.toolkit.SqlHelper;
import com.youyu.common.util.Assert;
import com.youyu.common.util.ObjUtil;
import com.youyu.framework.context.MerchantContextHolder;

/**
 * 带商户数据边界的仓储基类
 * <p>
 * <b>解决什么问题</b>：功能权限（RBAC）只能回答"能做什么"，回答不了
 * "能看到谁的数据"。商户 A 的员工无论怎么配角色，都只能操作本商户的数据，
 * 这是硬边界，不可配置。
 * <p>
 * <b>怎么做</b>：所有读写入口统一 append {@code merchant_id = ?} 条件。
 * 平台员工（{@code merchantId == 0}）不受限制，可见全平台数据。
 * <p>
 * <b>null 与 0 的区别</b>：{@link #PLATFORM_MERCHANT_ID} 表示平台身份；
 * {@code null} 只表示「没有商户归属」（C 端顾客、无登录上下文的异步线程），
 * 后者一律 fail closed，必须显式 {@code runAsPlatform} 才能跳过边界。
 * 「已登录」不是放行理由 —— 顾客凭登录态读到全平台数据属于越权，业务层的归属判定
 * （如按 {@code userId} 校验）必须在取回数据之后单独做。
 * <p>
 * <b>为什么用继承而不是拦截器</b>：范围可控且编译期强制——只有明确继承本类的
 * Repository 才会被隔离；误用的代价是"查不到数据"（fail closed），
 * 而不是"悄悄泄露全平台数据"。
 * <p>
 * <b>关于 wrapper 类型</b>：只有支持字符串列名的 wrapper（
 * {@link SmartQueryWrapper} / {@link UpdateWrapper}）才能被安全地追加条件。
 * 遇到其他类型直接抛异常，绝不静默放行。
 * <p>
 * 使用示例：
 * <pre>{@code
 * @Repository
 * public class ProductRepositoryImpl extends MerchantScopedRepositoryImpl<ProductDO, ProductMapper, Long>
 *         implements ProductRepository {
 *     // 无需任何额外代码，商户边界已由基类保证
 * }
 * }</pre>
 *
 * @author LiuWei
 * @since 2026/9/28
 */
public abstract class MerchantScopedRepositoryImpl<T extends Bean<K> & MerchantScoped, D extends BaseDao<T>, K extends Serializable>
        extends BaseRepositoryImpl<T, D, K> {

    /** 平台商户ID（平台自身是 0 号特殊商户） */
    protected static final long PLATFORM_MERCHANT_ID = MerchantContextHolder.PLATFORM_MERCHANT_ID;

    /**
     * 当前生效的商户ID
     * <p>
     * 统一从 {@link MerchantContextHolder} 取（它内部已优先读作用域声明、再回落登录上下文），
     * 这样同步请求、MQ 消费（{@code runAsMerchant}）、定时任务读的是同一个地方。
     *
     * @return 商户ID；平台为 0；顾客、未登录或异步线程无声明时为 null
     */
    @Nullable
    public static Long currentMerchantId() {
        return MerchantContextHolder.currentMerchantId();
    }

    /**
     * 当前是否受商户边界约束
     */
    public static boolean isMerchantScoped() {
        final Long merchantId = currentMerchantId();
        return merchantId != null && merchantId != PLATFORM_MERCHANT_ID;
    }

    /**
     * 判断当前是否允许访问受商户边界约束的数据
     * <p>
     * 判据只有一个：{@link MerchantContextHolder#currentMerchantId()} 能不能给出商户号。
     * <ul>
     *   <li>{@code >0}：商户员工，调用方随后会追加 {@code merchant_id = ?}</li>
     *   <li>{@code 0}：平台员工，不加条件（看全量）</li>
     *   <li>{@code null}：没有商户归属——C 端顾客，或没声明作用域的异步线程</li>
     * </ul>
     * {@code null} 一律 fail closed 抛异常，不做任何兜底放行。
     * <p>
     * <b>这里不看登录状态</b>：登录与否属于认证层，数据边界只认商户归属。
     * 顾客没有商户归属，凭「已登录」就放行等于允许任何顾客绕开商户过滤读到全平台数据；
     * 顾客要查自己的数据时，应<b>先按主键取回、再在业务层判归属</b>
     * （如 {@code OrderApplicationService#canView}），或走仓储的显式无边界方法
     * （如 {@code findByIdIgnoreScope}）。异步入口则用 {@code runAsPlatform} /
     * {@code runAsMerchant} 显式声明。
     */
    private void assertScopeAllowed(@Nullable Long merchantId) {
        if (merchantId != null) {
            return;
        }
        throw new IllegalStateException(
                "当前线程没有商户归属（顾客或异步线程），禁止访问受商户边界约束的数据（"
                        + "repository: " + repositoryName() + "）。"
                        + "如确为与商户无关的系统级操作（如 MQ 消费、库存回滚、定时任务、顾客按业务键的公开查询），"
                        + "请用 MerchantContextHolder.runAsPlatform(...) 显式包装；"
                        + "如是代表消息里的某个商户执行（如订单建单、超时关单），"
                        + "请用 MerchantContextHolder.runAsMerchant(merchantId, ...) 让数据边界继续生效。");
    }

    /**
     * 当前 repository 实现类名，仅用于异常信息便于定位
     */
    private String repositoryName() {
        return getClass().getSimpleName();
    }

    // ==================== 条件注入 ====================

    /**
     * 为查询 wrapper 追加商户边界条件
     * <p>
     * 平台员工 / 显式平台作用域时不做任何改动；无上下文则 fail closed 抛异常。
     *
     * @throws IllegalStateException 无商户上下文且未声明平台身份，或 wrapper 类型不支持字符串列名
     */
    protected Wrapper<T> scope(@Nullable Wrapper<T> wrapper) {
        if (wrapper == null) {
            return null;
        }
        final Long merchantId = currentMerchantId();
        assertScopeAllowed(merchantId);
        // 走到这里 merchantId 必定非空：0 = 平台，看全量；>0 = 商户，追加条件
        if (merchantId == PLATFORM_MERCHANT_ID) {
            return wrapper;
        }
        if (wrapper instanceof SmartQueryWrapper<T> smart) {
            return smart.eq(MerchantScoped.MERCHANT_ID, merchantId);
        }
        if (wrapper instanceof UpdateWrapper<T> update) {
            return update.eq(MerchantScoped.MERCHANT_ID, merchantId);
        }
        throw new IllegalStateException(
                "商户数据边界要求使用 SmartQueryWrapper 或 UpdateWrapper，当前类型: "
                        + wrapper.getClass().getName() + "。请勿使用 LambdaQueryWrapper 绕过商户隔离。");
    }

    /**
     * 新建带商户边界的查询条件
     */
    protected SmartQueryWrapper<T> scopeWrapper() {
        final Long merchantId = currentMerchantId();
        assertScopeAllowed(merchantId);
        SmartQueryWrapper<T> wrapper = new SmartQueryWrapper<>();
        return merchantId == PLATFORM_MERCHANT_ID
                ? wrapper
                : wrapper.eq(MerchantScoped.MERCHANT_ID, merchantId);
    }

    /**
     * 新建带商户边界的更新条件
     */
    protected UpdateWrapper<T> scopeUpdateWrapper() {
        UpdateWrapper<T> wrapper = new UpdateWrapper<>();
        scope(wrapper);
        return wrapper;
    }

    /**
     * 写入前纠正商户归属
     * <p>商户员工：强制覆盖为当前商户，<b>忽略</b>业务传入的值，
     * 防止商户 A 的员工把数据创建到商户 B 名下。
     * <p>平台员工（0）：保留业务显式指定的值（如平台代建商户商品）。
     */
    protected void fillMerchantId(T entity) {
        if (entity == null) {
            return;
        }
        final Long current = currentMerchantId();
        if (current != null && current != PLATFORM_MERCHANT_ID) {
            entity.setMerchantId(current);
        }
    }

    // ==================== 查询 ====================

    @Override
    public T get(K id) {
        if (id == null) {
            return null;
        }
        return selectOne(new SmartQueryWrapper<T>().eq(BaseDO.ID, id));
    }

    @Override
    public T getAny() {
        return getFirst(new SmartQueryWrapper<>());
    }

    @Override
    public T getByIdForUpdate(K id) {
        if (id == null) {
            return null;
        }
        SmartQueryWrapper<T> wrapper = new SmartQueryWrapper<T>()
                .eq(BaseDO.ID, id)
                .last("FOR UPDATE");
        return baseDao.selectOne(scope(wrapper));
    }

    @Override
    public List<T> findByIds(Collection<K> ids) {
        if (ids == null || ids.isEmpty()) {
            return new ArrayList<>();
        }
        return selectList(new SmartQueryWrapper<T>().in(BaseDO.ID, ids));
    }

    @Override
    public List<T> findAll() {
        return selectList(new SmartQueryWrapper<>());
    }

    @Override
    protected List<T> findByField(String field, Object value) {
        return selectList(new SmartQueryWrapper<T>().eq(field, value));
    }

    @Override
    protected T getUniqueByField(String uniqueField, Object value) {
        return selectOne(new SmartQueryWrapper<T>().eq(uniqueField, value));
    }

    @Override
    protected T getByUserId(Long userId) {
        Assert.notNull(userId);
        return selectOne(new SmartQueryWrapper<T>().eq("user_id", userId));
    }

    @Override
    public <W extends com.baomidou.mybatisplus.core.conditions.AbstractWrapper<T, String, W>> T getFirst(W wrapper) {
        wrapper.last("LIMIT 1");
        return baseDao.selectOne(scope(wrapper));
    }

    @Override
    public <W extends com.baomidou.mybatisplus.core.conditions.AbstractWrapper<T, String, W> & com.baomidou.mybatisplus.core.conditions.query.Query<W, T, String>> boolean exists(W queryWrapper) {        queryWrapper.select("1").last("LIMIT 1");
        return !baseDao.selectObjs(scope(queryWrapper)).isEmpty();
    }

    @Override
    protected T selectOne(Wrapper<T> queryWrapper) {
        return baseDao.selectOne(scope(queryWrapper));
    }

    @Override
    protected List<T> selectList(Wrapper<T> queryWrapper) {
        return baseDao.selectList(scope(queryWrapper));
    }

    @Override
    protected Long count(Wrapper<T> queryWrapper) {
        return baseDao.selectCount(scope(queryWrapper));
    }

    @Override
    protected Page<T> selectPage(Page<?> page, Wrapper<T> queryWrapper) {
        if (page.getSize() < 0) {
            List<T> list = baseDao.selectList(scope(queryWrapper));
            int size = list != null ? list.size() : 0;
            return new Page<T>(1, size, size).setList(list);
        }
        return baseDao.selectPage(ObjUtil.castType(page), scope(queryWrapper));
    }

    // ==================== 写入 ====================

    @Override
    @Transactional
    public void save(T entity) {
        fillMerchantId(entity);
        super.save(entity);
    }

    @Override
    @Transactional
    public boolean saveBatch(Collection<T> list) {
        return saveBatch(list, IService.DEFAULT_BATCH_SIZE);
    }

    @Override
    @Transactional
    public boolean saveBatch(Collection<T> list, int batchSize) {
        if (list == null || list.isEmpty()) {
            return false;
        }
        for (T entity : list) {
            fillMerchantId(entity);
            assertOwned(entity);
        }
        return super.saveBatch(list, batchSize);
    }

    @Override
    @Transactional
    public int update(T entity) {
        fillMerchantId(entity);
        if (entity == null || entity.getId() == null) {
            return 0;
        }
        return baseDao.update(entity, scopeById(entity.getId()));
    }

    @Override
    @Transactional
    public int update(T entity, Wrapper<T> updateWrapper) {
        if (updateWrapper == null) {
            return update(entity);
        }
        if (!(updateWrapper instanceof UpdateWrapper<T> wrapper)) {
            throw new IllegalStateException("更新条件必须使用 UpdateWrapper，当前类型: "
                    + updateWrapper.getClass().getName());
        }
        if (entity != null && entity.getId() != null) {
            wrapper.eq(BaseDO.ID, entity.getId());
        }
        return baseDao.update(entity, scope(wrapper));
    }

    @Override
    @Transactional
    public int update(Wrapper<T> updateWrapper) {
        return baseDao.update(null, scope(updateWrapper));
    }

    @Override
    @Transactional
    public boolean updateBatchById(Collection<T> list) {
        return updateBatchById(list, IService.DEFAULT_BATCH_SIZE);
    }

    @Override
    @Transactional
    public boolean updateBatchById(Collection<T> list, int batchSize) {
        if (list == null || list.isEmpty()) {
            return false;
        }
        final Long current = currentMerchantId();
        // 没有商户归属时必须先拦截：本方法不经过 scope()，直接落到 super 就等于绕过数据边界
        assertScopeAllowed(current);
        if (current == PLATFORM_MERCHANT_ID) {
            return super.updateBatchById(list, batchSize);
        }
        // 商户员工逐条兜底：updateById 无法带条件，只能先校验归属
        for (T entity : list) {
            if (!isOwnedByCurrentMerchant(entity)) {
                return false;
            }
        }
        final String sqlStatement = SqlHelper.getSqlStatement(mapperClass, SqlMethod.UPDATE_BY_ID);
        return SqlHelper.executeBatch(getSqlSessionFactory(), mbpLog, list, batchSize,
                (sqlSession, entity) -> {
                    MapperMethod.ParamMap<T> param = new MapperMethod.ParamMap<>();
                    param.put(Constants.ENTITY, entity);
                    sqlSession.update(sqlStatement, param);
                });
    }

    // ==================== 删除 ====================

    @Override
    @Transactional
    public boolean deleteById(K id) {
        return id != null && baseDao.delete(scopeById(id)) > 0;
    }

    @Override
    @Transactional
    public int deleteByIds(Collection<K> ids) {
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        final Long current = currentMerchantId();
        // 同 updateBatchById：不带边界的批量删除必须先确认身份，否则等于无条件删全表
        assertScopeAllowed(current);
        if (current == PLATFORM_MERCHANT_ID) {
            return baseDao.deleteByIds(ids);
        }
        return baseDao.delete(scopeWrapper().in(BaseDO.ID, ids));
    }

    @Override
    @Transactional
    protected int delete(UpdateWrapper<T> wrapper) {
        return baseDao.delete(scope(wrapper));
    }

    @Override
    @Transactional
    protected int update(UpdateWrapper<T> wrapper) {
        return baseDao.update(null, scope(wrapper));
    }

    @Override
    @Transactional
    protected int update(T toUpdate, UpdateWrapper<T> wrapper) {
        return baseDao.update(toUpdate, scope(wrapper));
    }

    // ==================== 内部工具 ====================

    private UpdateWrapper<T> scopeById(K id) {
        UpdateWrapper<T> wrapper = new UpdateWrapper<T>().eq(BaseDO.ID, id);
        scope(wrapper);
        return wrapper;
    }

    private boolean isOwnedByCurrentMerchant(T entity) {
        final Long current = currentMerchantId();
        if (current == null) {
            return true;
        }
        final Long entityMerchant = entity.getMerchantId();
        // 允许更新商户员工自己（merchant_id 会被强制改写为当前商户）
        return entityMerchant == null || current.equals(entityMerchant);
    }

    private void assertOwned(T entity) {
        if (!isOwnedByCurrentMerchant(entity)) {
            throw new IllegalArgumentException(I18N.msg(BaseI18nKey.DATA_NOT_BELONG_TO_MERCHANT));
        }
    }
}

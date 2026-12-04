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
import com.youyu.framework.context.UserContextHolder;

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
    protected static final long PLATFORM_MERCHANT_ID = MerchantScoped.PLATFORM_MERCHANT_ID;

    /**
     * 当前请求的商户ID
     * @return 商户ID；平台为 0；顾客、未登录或异步线程无上下文时为 null
     */
    @Nullable
    public static Long currentMerchantId() {
        return UserContextHolder.getMerchantId();
    }

    /**
     * 当前请求是否受商户边界约束
     */
    public static boolean isMerchantScoped() {
        return UserContextHolder.isMerchantScoped();
    }

    /**
     * 判断当前是否允许跳过商户边界
     * <p>
     * 只有三种情况允许：
     * <ol>
     *   <li>当前上下文有非 0 的 {@code merchantId} —— 商户员工，正常限定，无需处理</li>
     *   <li>已登录且 {@code merchantId == 0} —— 平台员工，本就该看全量</li>
     *   <li>{@link MerchantContextHolder#isPlatformScope()} —— 异步入口用
     *       {@code runAsPlatform} 显式声明的平台级操作</li>
     * </ol>
     * 其余情况（<b>完全没有登录上下文</b>，即 {@code UserInfo.EMPTY}）一律 fail closed 抛异常。
     * 原来是「拿不到 merchantId 就放行」，那会让任何漏带上下文的异步入口
     * （MQ 消费线程、定时任务）静默获得全表可见性 —— 属于隐式越权，且没有任何日志痕迹。
     */
    private void assertScopeAllowed(@Nullable Long merchantId) {
        if (merchantId != null && merchantId != PLATFORM_MERCHANT_ID) {
            return;
        }
        if (UserContextHolder.isLogin()) {
            return;
        }
        if (MerchantContextHolder.isPlatformScope()) {
            return;
        }
        throw new IllegalStateException(
                "当前线程无登录上下文且未声明平台身份，禁止访问受商户边界约束的数据（"
                        + "repository: " + repositoryName() + "）。"
                        + "如确为与商户无关的系统级操作（如 MQ 消费、库存回滚、定时任务），"
                        + "请用 MerchantContextHolder.runAsPlatform(...) 显式包装；"
                        + "如为代某个商户执行，请显式传入该 merchantId 条件。");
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
        if (merchantId == null || merchantId == PLATFORM_MERCHANT_ID) {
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
        return merchantId == null || merchantId == PLATFORM_MERCHANT_ID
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
        if (currentMerchantId() == null) {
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
        if (currentMerchantId() == null) {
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

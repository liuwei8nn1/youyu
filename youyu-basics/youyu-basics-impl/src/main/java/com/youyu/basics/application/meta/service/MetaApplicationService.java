package com.youyu.basics.application.meta.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.youyu.basics.api.meta.MetaCacheConstants;
import com.youyu.basics.api.meta.MetaDomain;
import com.youyu.basics.api.meta.MetaType;
import com.youyu.basics.api.meta.MetaValue;
import com.youyu.basics.api.meta.dto.MetaValueVO;
import com.youyu.basics.application.meta.dto.MetaCreateRequest;
import com.youyu.basics.application.meta.dto.MetaPageRequest;
import com.youyu.basics.application.meta.dto.MetaUpdateRequest;
import com.youyu.basics.api.constant.BasicsI18nKey;
import com.youyu.basics.domain.meta.model.MetaConfig;
import com.youyu.basics.domain.meta.query.MetaPageQuery;
import com.youyu.basics.domain.meta.repository.MetaRepository;
import com.youyu.common.enums.EnableStatus;
import com.youyu.common.exception.GenericErrorCode;
import com.youyu.common.i18n.I18N;
import com.youyu.common.util.JacksonJsonUtil;
import com.youyu.common.util.StringUtil;
import com.youyu.framework.cache.sync.core.CacheCleanHandler;
import com.youyu.framework.cache.sync.core.CacheSyncPublisher;
import com.youyu.framework.context.MerchantContextHolder;
import com.youyu.framework.datasource.mybatis.Page;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.Map;
import java.util.List;
import java.util.Optional;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.i18n.AssertBusiness;

/**
 * meta 配置应用服务（内部读取 + 管理端 CRUD）。
 * <p>
 * <b>类型封闭</b>：只接受 {@link MetaType} 白名单里的类型，后台无法凭空新增一种配置。
 * <p>
 * <b>写入后失效</b>：先清本机缓存，再在事务提交后发布广播（{@code delay=2000}）。
 * 框架对 {@code delay>0} 的处理是「提交后立即清一次 + 2 秒后再清一次」，
 * 第二次用来兜住「提交前有并发读把旧值重新装回缓存」的极端窗口。
 * <p>
 * <b>商户边界</b>：管理端读写由租户插件强制追加 {@code merchant_id}；内部读取的商户号
 * 由调用方显式传入。
 * <p>
 * <b>默认值回落</b>：只有「自己的行不存在」才回落 {@link MetaConfig#DEFAULT_MERCHANT_ID}（-1）；
 * 自己的行存在但 {@code status=0} 属于<b>显式关闭</b>，是终态，绝不回落。
 * {@code 0}（平台自营）是一个普通商户，永远不作为别人的默认值。
 * <p>
 * <b>领域分区</b>：{@code yy_meta} 是多服务共用的表，所有读写都带 {@code domain}
 * （取 {@link MetaType#getDomain()} / {@link MetaDomain}），各领域只操作自己的数据。
 * <p>
 * <b>本地缓存</b>：本类自己持有 Caffeine 缓存并实现 {@link CacheCleanHandler}——
 * 谁持有缓存谁清理，不再额外拆一个只做转发的处理器。
 */
@Slf4j
@Service
public class MetaApplicationService implements CacheCleanHandler {

    /** 单个配置值上限（字符数）：64KB，挡住把 TEXT 当对象存储用 */
    private static final int MAX_VALUE_LENGTH = 64 * 1024;

    /** 管理端单页上限，挡住 pageSize=-1（框架的“不分页”语义）和超大页 */
    private static final long MAX_PAGE_SIZE = 100;

    /** 延迟双删的第二刀（毫秒） */
    private static final int DELAYED_EVICT_MILLIS = 2000;

    private static final Duration CACHE_TTL = Duration.ofMinutes(30);
    private static final int CACHE_MAX_SIZE = 2000;

    /** 本地缓存：Key = domain:merchantId:metaType；未配置用 Optional.empty()，禁用存原始 VO */
    private final Cache<String, Optional<MetaValueVO>> cache = Caffeine.newBuilder()
            .expireAfterWrite(CACHE_TTL)
            .maximumSize(CACHE_MAX_SIZE)
            .build();

    private final MetaRepository metaRepository;
    private final ObjectProvider<CacheSyncPublisher> cacheSyncPublisherProvider;

    public MetaApplicationService(MetaRepository metaRepository,
                                  ObjectProvider<CacheSyncPublisher> cacheSyncPublisherProvider) {
        this.metaRepository = metaRepository;
        this.cacheSyncPublisherProvider = cacheSyncPublisherProvider;
    }

    // ==================== 内部读取（SDK） ====================

    /**
     * 读取指定商户的指定类型配置（带本地缓存）。
     * <p>
     * 存在（含禁用）就缓存并返回；不存在返回 {@code null}，并缓存空占位，避免反复查库。
     * 禁用状态不在这里吞掉，由 SDK 决定是否使用，否则 SDK 无法缓存「已禁用」。
     *
     * @param merchantId 商户ID（{@code -1}=平台默认，{@code 0}=平台自营，{@code >0}=入驻商户）
     * @param metaType   配置类型（{@link MetaType#getValue()}）
     * @return 配置值；不存在时返回 {@code null}；已禁用时 {@code status=0}
     */
    public MetaValueVO get(Long merchantId, Integer metaType) {
        AssertBusiness.assertNotNull(merchantId, BasicsI18nKey.META_MERCHANT_REQUIRED);
        MetaType type = requireType(metaType);
        MetaValueVO own = load(type, merchantId);
        if (own != null) {
            // 有行就是终态：status=0 表示「显式关闭」，也原样返回由 SDK 判空，不能继续往下回落
            return own;
        }
        // 没配才吃默认（-1）；直营商户（0）同样有默认可继承
        return merchantId == MetaConfig.DEFAULT_MERCHANT_ID ? null
                : load(type, MetaConfig.DEFAULT_MERCHANT_ID);
    }

    /**
     * 按单个作用域读取（含本地缓存）；不存在返回 {@code null}。
     * <p>
     * 默认层与商户层各占一个 cacheKey，改默认值时 {@link #evictAll()} 会把两层一起清掉。
     */
    private MetaValueVO load(MetaType type, Long merchantId) {
        String cacheKey = type.cacheKey(merchantId);
        Optional<MetaValueVO> cached = cache.getIfPresent(cacheKey);
        if (cached != null) {
            return cached.orElse(null);
        }
        MetaConfig meta = metaRepository.findByDomainAndMerchantAndTypeIgnoreScope(
                type.getDomain(), merchantId, type.getValue());
        if (meta == null) {
            cache.put(cacheKey, Optional.empty());
            return null;
        }
        MetaValueVO value = toValueVO(meta);
        cache.put(cacheKey, Optional.of(value));
        return value;
    }

    // ==================== 平台默认层（merchant_id = -1） ====================

    /**
     * 平台默认配置；未配置返回 {@code null}。
     * <p>
     * 只读单条，不走缓存：管理端列表要的是「当前库里是什么」，运维刚保存的值必须立刻可见。
     */
    public MetaConfig findDefault(MetaType type) {
        return metaRepository.findByDomainAndMerchantAndTypeIgnoreScope(
                type.getDomain(), MetaConfig.DEFAULT_MERCHANT_ID, type.getValue());
    }

    /**
     * 保存平台默认配置：没有就建，有就改（{@link MetaConfig#DEFAULT_MERCHANT_ID} 一种类型只有一行）。
     * <p>
     * 值必须是该类型对应的 JSON，校验规则与商户自建配置完全一致（类型白名单在 {@link MetaType}）。
     * 写入后清本机缓存并广播失效，让所有商户的回落值同时更新。
     */
    @Transactional
    public void saveDefault(Integer metaType, String name, String value, Integer status) {
        MetaType type = requireType(metaType);
        String finalName = StringUtil.isBlank(name) ? type.name() : requireName(name);
        validateValue(type, value);
        Integer finalStatus = status == null ? EnableStatus.ENABLED.getValue() : status;
        requireStatus(finalStatus);

        MetaConfig existing = findDefault(type);
        if (existing == null) {
            Long id;
            try {
                id = metaRepository.save(new MetaConfig(null, MetaConfig.DEFAULT_MERCHANT_ID, type.getDomain(),
                        type.getValue(), finalName, value, finalStatus, null));
            } catch (DuplicateKeyException e) {
                throw BusinessFaultException.withKey(GenericErrorCode.RESOURCE_ALREADY_EXISTS, BasicsI18nKey.META_ALREADY_EXISTS);
            }
            log.info("[meta] 新建平台默认配置: id={}, type={}", id, type.name());
        } else {
            boolean updated = metaRepository.updateDefault(new MetaConfig(existing.id(), MetaConfig.DEFAULT_MERCHANT_ID,
                    type.getDomain(), type.getValue(), finalName, value, finalStatus, existing.updateTime()));
            if (!updated) {
                throw BusinessFaultException.of(BasicsI18nKey.META_UPDATE_FAILED);
            }
            log.info("[meta] 修改平台默认配置: id={}, type={}", existing.id(), type.name());
        }
        evictAll();
    }

    // ==================== 管理端 ====================

    /** 分页查询（范围恒等于登录身份：商户员工=本商户，平台员工=平台自营 {@code 0}） */
    public Page<MetaConfig> page(Page<?> page, MetaPageRequest request) {
        MetaPageQuery query = new MetaPageQuery(
                requireDomain(request.getDomain()), request.getMetaType(),
                request.getName(), request.getStatus());
        return metaRepository.page(page, query);
    }

    /** 详情（含配置值，供编辑回显） */
    public MetaConfig detail(Long id) {
        return requireMeta(id);
    }

    /**
     * 新建配置。
     * <p>
     * 归属就是当前商户边界：商户员工写本商户、平台员工写平台自营（{@code 0}），
     * 不接受请求体自报商户号。
     */
    @Transactional
    public void create(MetaCreateRequest request) {
        Long merchantId = requireCurrentMerchantId();
        MetaType type = requireType(request.getMetaType());
        if (type.isPlatformDefaultOnly()) {
            throw BusinessFaultException.of(BasicsI18nKey.META_TYPE_DEFAULT_ONLY);
        }
        String name = requireName(request.getName());
        validateValue(type, request.getValue());
        Integer status = request.getStatus() == null ? EnableStatus.ENABLED.getValue() : request.getStatus();
        requireStatus(status);

        if (metaRepository.existsType(type.getDomain(), merchantId, type.getValue())) {
            throw BusinessFaultException.withKey(GenericErrorCode.RESOURCE_ALREADY_EXISTS, BasicsI18nKey.META_ALREADY_EXISTS);
        }
        MetaConfig meta = new MetaConfig(null, merchantId, type.getDomain(), type.getValue(),
                name, request.getValue(), status, null);
        try {
            Long id = metaRepository.save(meta);
            log.info("[meta] 新建配置: id={}, merchantId={}, type={}", id, merchantId, type.name());
        } catch (DuplicateKeyException e) {
            // 并发新建同商户同类型：前置 exists 可能同时通过，最终由唯一键兜底
            throw BusinessFaultException.withKey(GenericErrorCode.RESOURCE_ALREADY_EXISTS, BasicsI18nKey.META_ALREADY_EXISTS);
        }
        evictAll();
    }

    /** 修改配置（类型与商户不可改） */
    @Transactional
    public void update(MetaUpdateRequest request) {
        MetaConfig meta = requireMeta(request.getId());
        MetaType type = requireType(meta.metaType());
        if (type.isPlatformDefaultOnly()) {
            throw BusinessFaultException.of(BasicsI18nKey.META_TYPE_DEFAULT_ONLY);
        }
        String name = requireName(request.getName());
        validateValue(type, request.getValue());
        requireStatus(request.getStatus());

        MetaConfig updated = new MetaConfig(meta.id(), meta.merchantId(), meta.domain(), meta.metaType(),
                name, request.getValue(), request.getStatus(), meta.updateTime());
        if (!metaRepository.update(updated)) {
            throw BusinessFaultException.of(BasicsI18nKey.META_UPDATE_FAILED);
        }
        log.info("[meta] 修改配置: id={}, merchantId={}, type={}", meta.id(), meta.merchantId(), type.name());
        evictAll();
    }

    /** 逻辑删除配置 */
    @Transactional
    public void delete(Long id) {
        MetaConfig meta = requireMeta(id);
        if (!metaRepository.deleteById(id)) {
            throw BusinessFaultException.of(BasicsI18nKey.META_DELETE_FAILED);
        }
        log.info("[meta] 删除配置: id={}, merchantId={}, type={}", id, meta.merchantId(), meta.metaType());
        evictAll();
    }

    // ==================== 校验与工具 ====================

    private MetaConfig requireMeta(Long id) {
        AssertBusiness.assertNotNull(id, BasicsI18nKey.META_ID_REQUIRED);
        MetaConfig meta = metaRepository.findById(id);
        AssertBusiness.assertNotNullWithCode(meta, GenericErrorCode.RESOURCE_NOT_FOUND, BasicsI18nKey.META_NOT_FOUND);
        return meta;
    }

    private MetaType requireType(Integer metaType) {
        AssertBusiness.assertNotNull(metaType, BasicsI18nKey.META_TYPE_REQUIRED);
        MetaType type = MetaType.of(metaType);
        AssertBusiness.assertNotNull(type, BasicsI18nKey.META_TYPE_UNSUPPORTED,  metaType);
        return type;
    }

    private String requireName(String name) {
        if (StringUtil.isBlank(name)) {
            throw BusinessFaultException.of(BasicsI18nKey.META_NAME_REQUIRED);
        }
        return name.trim();
    }

    private void requireStatus(Integer status) {
        AssertBusiness.assertNotNull(EnableStatus.of(status), BasicsI18nKey.META_STATUS_INVALID);
    }

    private void validateValue(MetaType type, String value) {
        if (StringUtil.isBlank(value)) {
            throw BusinessFaultException.of(BasicsI18nKey.META_VALUE_REQUIRED);
        }
        if (value.length() > MAX_VALUE_LENGTH) {
            throw BusinessFaultException.of(BasicsI18nKey.META_VALUE_TOO_LARGE,  MAX_VALUE_LENGTH);
        }
        MetaValue parsed;
        try {
            parsed = JacksonJsonUtil.fromJson(value, type.getValueType());
        } catch (RuntimeException e) {
            String reason = e.getCause() == null ? e.getMessage() : e.getCause().getMessage();
            throw BusinessFaultException.of(BasicsI18nKey.META_VALUE_INVALID,  reason);
        }
        AssertBusiness.assertNotNull(parsed, BasicsI18nKey.META_VALUE_INVALID);
        parsed.validate();
    }

    private Long requireCurrentMerchantId() {
        Long merchantId = MerchantContextHolder.currentMerchantId();
        if (merchantId == null) {
            throw new IllegalStateException("当前线程没有商户归属，无法写 meta 配置");
        }
        return merchantId;
    }

    /**
     * 校验分页过滤的领域；不传表示不过滤。
     */
    private String requireDomain(String domain) {
        if (StringUtil.isBlank(domain)) {
            return null;
        }
        AssertBusiness.assertNotNull(MetaDomain.of(domain), BasicsI18nKey.META_DOMAIN_INVALID,  domain);
        return domain;
    }

    /**
     * 清本机缓存 + 广播失效。
     * <p>
     * 必须在事务方法内调用：{@code afterTransaction=true} 会把发布推迟到提交之后，
     * 回滚时不会发出「已删除」的假消息。
     * <p>
     * 拿不到 {@link CacheSyncPublisher} 说明缓存同步没开或 Redis 不可用，此时直接抛异常：
     * 静默跳过会让其它实例长期读旧配置，属于必须暴露的配置错误。
     */
    private void evictAll() {
        CacheSyncPublisher publisher = cacheSyncPublisherProvider.getIfAvailable();
        if (publisher == null) {
            throw new IllegalStateException(
                    "meta 配置写入需要缓存同步，但未找到 CacheSyncPublisher；"
                            + "请开启 youyu.cache-sync.enabled=true 并确认 Redis 可用");
        }
        cache.invalidateAll();
        publisher.publishCacheClean(MetaCacheConstants.TYPE, MetaCacheConstants.SUB_TYPE,
                MetaCacheConstants.ALL_KEY, DELAYED_EVICT_MILLIS, true);
    }

    // ==================== 缓存清理（谁持有缓存谁清理） ====================

    @Override
    public String supportType() {
        return MetaCacheConstants.TYPE;
    }

    @Override
    public String supportSubType() {
        return MetaCacheConstants.SUB_TYPE;
    }

    @Override
    public void cacheSync(String type, String subType, String cacheKey, Map<String, String> metadata) {
        cache.invalidateAll();
    }

    private MetaValueVO toValueVO(MetaConfig meta) {
        MetaValueVO value = new MetaValueVO();
        value.setDomain(meta.domain());
        value.setMerchantId(meta.merchantId());
        value.setMetaType(meta.metaType());
        value.setName(meta.name());
        value.setValue(meta.value());
        value.setStatus(meta.status());
        return value;
    }

}

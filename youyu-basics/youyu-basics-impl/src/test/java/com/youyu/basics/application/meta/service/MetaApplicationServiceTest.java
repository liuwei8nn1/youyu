package com.youyu.basics.application.meta.service;

import com.youyu.basics.api.meta.MetaType;
import com.youyu.basics.api.meta.dto.MetaValueVO;
import com.youyu.basics.application.meta.dto.MetaCreateRequest;
import com.youyu.basics.application.meta.dto.MetaPageRequest;
import com.youyu.basics.domain.meta.model.MetaConfig;
import com.youyu.basics.domain.meta.query.MetaPageQuery;
import com.youyu.basics.domain.meta.repository.MetaRepository;
import com.youyu.common.enums.EnableStatus;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.i18n.I18N;
import com.youyu.framework.cache.sync.core.CacheSyncPublisher;
import com.youyu.framework.context.MerchantContextHolder;
import com.youyu.framework.datasource.mybatis.Page;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.support.ResourceBundleMessageSource;

import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.fail;

/**
 * {@link MetaApplicationService} 的缓存与管理端商户解析。
 * <p>
 * 不启动 Spring / DB：仓储、广播、ObjectProvider 都用最小假实现。
 */
public class MetaApplicationServiceTest {

    @Before
    public void initI18n() {
        ResourceBundleMessageSource source = new ResourceBundleMessageSource();
        source.setBasenames("base", "messages");
        source.setDefaultEncoding("UTF-8");
        I18N.messageSource = source;
        I18N.localeSupplier = () -> Locale.SIMPLIFIED_CHINESE;
    }

    @After
    public void clearI18n() {
        I18N.messageSource = null;
    }

    @Test
    public void getShouldCacheMissing() {
        FakeMetaRepository repository = new FakeMetaRepository();
        MetaApplicationService service = newService(repository, null);

        // 自己的行和默认行都不存在：两次查询（0 → -1）后都把空占位缓存下来
        assertNull(service.get(0L, MetaType.CUSTOMER_SERVICE.getValue()));
        assertNull(service.get(0L, MetaType.CUSTOMER_SERVICE.getValue()));
        assertEquals(2, repository.findCalls);
    }

    @Test
    public void getShouldCacheDisabled() {
        FakeMetaRepository repository = new FakeMetaRepository();
        repository.rows.put(0L, new MetaConfig(1L, 0L, MetaType.CUSTOMER_SERVICE.getDomain(),
                MetaType.CUSTOMER_SERVICE.getValue(), "客服", "{}",
                EnableStatus.DISABLED.getValue(), null));
        MetaApplicationService service = newService(repository, null);

        MetaValueVO first = service.get(0L, MetaType.CUSTOMER_SERVICE.getValue());
        MetaValueVO second = service.get(0L, MetaType.CUSTOMER_SERVICE.getValue());
        assertNotNull(first);
        assertEquals(EnableStatus.DISABLED.getValue(), first.getStatus());
        assertNotNull(second);
        assertEquals(1, repository.findCalls);
    }

    @Test
    public void getShouldFallBackToDefaultWhenMerchantHasNoConfig() {
        FakeMetaRepository repository = new FakeMetaRepository();
        repository.rows.put(MetaConfig.DEFAULT_MERCHANT_ID, defaultConfig());
        MetaApplicationService service = newService(repository, null);

        MetaValueVO value = service.get(5L, MetaType.CUSTOMER_SERVICE.getValue());

        assertNotNull(value);
        assertEquals("{}", value.getValue());
        // merchantId 就是「这条值从哪来」：-1 = 继承默认，调用方据此判断是否被覆盖
        assertEquals(MetaConfig.DEFAULT_MERCHANT_ID, value.getMerchantId().longValue());
    }

    @Test
    public void getShouldNotFallBackWhenMerchantExplicitlyDisabled() {
        FakeMetaRepository repository = new FakeMetaRepository();
        repository.rows.put(5L, new MetaConfig(2L, 5L, MetaType.CUSTOMER_SERVICE.getDomain(),
                MetaType.CUSTOMER_SERVICE.getValue(), "客服", "{}",
                EnableStatus.DISABLED.getValue(), null));
        repository.rows.put(MetaConfig.DEFAULT_MERCHANT_ID, defaultConfig());
        MetaApplicationService service = newService(repository, null);

        MetaValueVO value = service.get(5L, MetaType.CUSTOMER_SERVICE.getValue());

        // 显式关闭是终态：不能再把默认值捡回来，否则「我不想挂客服电话」这个动作等于没做
        assertNotNull(value);
        assertEquals(EnableStatus.DISABLED.getValue(), value.getStatus());
        assertEquals(5L, value.getMerchantId().longValue());
    }

    @Test
    public void getShouldNeverUsePlatformOwnConfigAsDefault() {
        FakeMetaRepository repository = new FakeMetaRepository();
        // 只有平台自营（0）配过，商户 5 没配：不能把 0 当成兜底
        repository.rows.put(0L, new MetaConfig(3L, 0L, MetaType.CUSTOMER_SERVICE.getDomain(),
                MetaType.CUSTOMER_SERVICE.getValue(), "客服", "{}",
                EnableStatus.ENABLED.getValue(), null));
        MetaApplicationService service = newService(repository, null);

        assertNull(service.get(5L, MetaType.CUSTOMER_SERVICE.getValue()));
    }

    @Test
    public void saveDefaultShouldWriteDefaultMerchantScope() {
        FakeMetaRepository repository = new FakeMetaRepository();
        FakePublisher publisher = new FakePublisher();
        MetaApplicationService service = newService(repository, publisher);

        MerchantContextHolder.setMerchantId(MerchantContextHolder.PLATFORM_MERCHANT_ID);
        try {
            service.saveDefault(MetaType.CUSTOMER_SERVICE.getValue(), null, "{\"phone\":\"400-000-0000\"}", null);
        } finally {
            MerchantContextHolder.clear();
        }

        assertNotNull(repository.saved);
        assertEquals("默认层落在 -1，不占直营商户（0）那一行",
                MetaConfig.DEFAULT_MERCHANT_ID, repository.saved.merchantId().longValue());
        assertEquals("名称留空时取类型名", "CUSTOMER_SERVICE", repository.saved.name());
        assertEquals(EnableStatus.ENABLED.getValue().intValue(), repository.saved.status().intValue());
        assertEquals(1, publisher.calls);
    }

    @Test
    public void saveDefaultShouldUpdateExistingRow() {
        FakeMetaRepository repository = new FakeMetaRepository();
        repository.rows.put(MetaConfig.DEFAULT_MERCHANT_ID, defaultConfig());
        MetaApplicationService service = newService(repository, new FakePublisher());

        service.saveDefault(MetaType.CUSTOMER_SERVICE.getValue(), "客服默认", "{\"email\":\"a@b.com\"}",
                EnableStatus.DISABLED.getValue());

        assertNull("已有的默认行不应该再插一条", repository.saved);
        assertNotNull(repository.updated);
        assertEquals(10L, repository.updated.id().longValue());
        assertEquals("客服默认", repository.updated.name());
        assertEquals(EnableStatus.DISABLED.getValue().intValue(), repository.updated.status().intValue());
    }

    @Test
    public void saveDefaultShouldRejectNonJsonValue() {
        MetaApplicationService service = newService(new FakeMetaRepository(), new FakePublisher());

        try {
            service.saveDefault(MetaType.CUSTOMER_SERVICE.getValue(), null, "phone=400", null);
            fail("非 JSON 的配置值应被拒绝");
        } catch (BusinessFaultException expected) {
            // expected
        }
    }

    private static MetaConfig defaultConfig() {
        return new MetaConfig(10L, MetaConfig.DEFAULT_MERCHANT_ID, MetaType.CUSTOMER_SERVICE.getDomain(),
                MetaType.CUSTOMER_SERVICE.getValue(), "客服", "{}", EnableStatus.ENABLED.getValue(), null);
    }

    @Test
    public void pageShouldRejectUnknownDomain() {
        MetaApplicationService service = newService(new FakeMetaRepository(), null);
        MetaPageRequest request = new MetaPageRequest();
        request.setDomain("unknown");

        try {
            service.page(new Page<>(), request);
            fail("未知领域应抛 BusinessFaultException");
        } catch (BusinessFaultException expected) {
            // expected
        }
    }

    @Test
    public void createShouldUseDeclaredMerchantScope() {
        FakeMetaRepository repository = new FakeMetaRepository();
        FakePublisher publisher = new FakePublisher();
        MetaApplicationService service = newService(repository, publisher);
        MetaCreateRequest request = createRequest();

        // 显式声明代表商户 7 建配置（系统流程 / 总台入口）：归属就是 7
        MerchantContextHolder.runAsMerchant(7L, () -> service.create(request));

        assertNotNull(repository.saved);
        assertEquals(7L, repository.saved.merchantId().longValue());
        assertEquals(1, publisher.calls);
    }

    @Test
    public void createShouldFallBackToPlatformMerchantWhenNoScopeDeclared() {
        FakeMetaRepository repository = new FakeMetaRepository();
        MetaApplicationService service = newService(repository, new FakePublisher());

        MerchantContextHolder.setMerchantId(MerchantContextHolder.PLATFORM_MERCHANT_ID);
        try {
            service.create(createRequest());
        } finally {
            MerchantContextHolder.clear();
        }

        assertNotNull(repository.saved);
        assertEquals("平台自营建的配置归 0，不会落到别家名下",
                0L, repository.saved.merchantId().longValue());
    }

    @Test
    public void createShouldForceCurrentMerchantForMerchantStaff() {
        FakeMetaRepository repository = new FakeMetaRepository();
        FakePublisher publisher = new FakePublisher();
        MetaApplicationService service = newService(repository, publisher);
        MetaCreateRequest request = createRequest();

        MerchantContextHolder.runAsMerchant(5L, () -> service.create(request));

        assertNotNull(repository.saved);
        assertEquals(5L, repository.saved.merchantId().longValue());
        assertEquals(1, publisher.calls);
    }

    @Test
    public void createShouldRejectPlatformDefaultOnlyType() {
        FakeMetaRepository repository = new FakeMetaRepository();
        MetaApplicationService service = newService(repository, new FakePublisher());
        MetaCreateRequest request = new MetaCreateRequest();
        request.setMetaType(MetaType.AI_KNOWLEDGE_RETRIEVE.getValue());
        request.setName("检索调优");
        request.setValue("{}");
        request.setStatus(EnableStatus.ENABLED.getValue());

        MerchantContextHolder.runAsMerchant(5L, () -> {
            try {
                service.create(request);
                fail("平台默认层专属类型不允许商户自建");
            } catch (BusinessFaultException expected) {
                // expected
            }
        });
        assertNull(repository.saved);
    }

    private MetaApplicationService newService(FakeMetaRepository repository, FakePublisher publisher) {
        return new MetaApplicationService(repository, new FakeObjectProvider<>(publisher));
    }

    private MetaCreateRequest createRequest() {
        MetaCreateRequest request = new MetaCreateRequest();
        request.setMetaType(MetaType.CUSTOMER_SERVICE.getValue());
        request.setName("客服");
        request.setValue("{\"phone\":\"400-000-0000\"}");
        request.setStatus(EnableStatus.ENABLED.getValue());
        return request;
    }

    private static final class FakeMetaRepository implements MetaRepository {

        /** 按 merchantId 存的「库内行」，缺失 = 该作用域没配 */
        private final Map<Long, MetaConfig> rows = new HashMap<>();
        private int findCalls;
        private MetaConfig saved;
        private MetaConfig updated;

        @Override
        public MetaConfig findByDomainAndMerchantAndTypeIgnoreScope(String domain, Long merchantId, Integer metaType) {
            findCalls++;
            return rows.get(merchantId);
        }

        @Override
        public Page<MetaConfig> page(Page<?> page, MetaPageQuery query) {
            throw new AssertionError("未知领域不应进入分页查询");
        }

        @Override
        public MetaConfig findById(Long id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean existsType(String domain, Long merchantId, Integer metaType) {
            return false;
        }

        @Override
        public Long save(MetaConfig meta) {
            saved = meta;
            return 1L;
        }

        @Override
        public boolean update(MetaConfig meta) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean updateDefault(MetaConfig meta) {
            updated = meta;
            return true;
        }

        @Override
        public boolean deleteById(Long id) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class FakePublisher implements CacheSyncPublisher {

        private int calls;

        @Override
        public void publishCacheClean(String type, String subType, String cacheKey,
                                      int delayedMillis, Map<String, String> metadata, boolean afterTransaction) {
            calls++;
        }
    }

    private static final class FakeObjectProvider<T> implements ObjectProvider<T> {

        private final T value;

        private FakeObjectProvider(T value) {
            this.value = value;
        }

        @Override
        public T getObject() {
            return value;
        }

        @Override
        public T getObject(Object... args) {
            return value;
        }

        @Override
        public T getIfAvailable() {
            return value;
        }

        @Override
        public Iterator<T> iterator() {
            return Collections.singleton(value).iterator();
        }
    }
}

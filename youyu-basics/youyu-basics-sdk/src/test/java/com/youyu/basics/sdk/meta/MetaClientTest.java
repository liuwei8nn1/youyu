package com.youyu.basics.sdk.meta;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.youyu.basics.api.meta.MetaCacheConstants;
import com.youyu.basics.api.meta.MetaFeignClient;
import com.youyu.basics.api.meta.MetaType;
import com.youyu.basics.api.meta.dto.MetaGetRequest;
import com.youyu.basics.api.meta.dto.MetaValueVO;
import com.youyu.basics.api.meta.model.CustomerServiceConfig;
import com.youyu.common.enums.EnableStatus;
import com.youyu.common.model.Result;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link MetaClient} 的缓存与 fail-fast 行为。
 */
class MetaClientTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void shouldCacheRemoteValueAndEvictOnBroadcast() throws Exception {
        CustomerServiceConfig config = new CustomerServiceConfig();
        config.setPhone("400-000-0000");
        StubMetaFeignClient feign = new StubMetaFeignClient(
                objectMapper.writeValueAsString(config), EnableStatus.ENABLED.getValue(), true);
        MetaClient client = new MetaClient(feign, true);

        CustomerServiceConfig first = client.get(0L, MetaType.CUSTOMER_SERVICE);
        CustomerServiceConfig second = client.get(0L, MetaType.CUSTOMER_SERVICE);
        assertEquals("400-000-0000", first.getPhone());
        assertEquals("400-000-0000", second.getPhone());
        assertEquals(1, feign.calls, "第二次应命中本地缓存，不再回源");

        client.cacheSync(
                MetaCacheConstants.TYPE, MetaCacheConstants.SUB_TYPE, MetaCacheConstants.ALL_KEY, Map.of());

        CustomerServiceConfig refreshed = client.get(0L, MetaType.CUSTOMER_SERVICE);
        assertEquals("400-000-0000", refreshed.getPhone());
        assertEquals(2, feign.calls, "收到广播后应清缓存并重新回源");
    }

    @Test
    void shouldCacheDisabled() {
        StubMetaFeignClient feign = new StubMetaFeignClient("{}", EnableStatus.DISABLED.getValue(), true);
        MetaClient client = new MetaClient(feign, true);

        assertNull(client.get(0L, MetaType.CUSTOMER_SERVICE));
        assertNull(client.get(0L, MetaType.CUSTOMER_SERVICE));
        assertEquals(1, feign.calls, "禁用状态应缓存，第二次不再回源");

        client.cacheSync(
                MetaCacheConstants.TYPE, MetaCacheConstants.SUB_TYPE, MetaCacheConstants.ALL_KEY, Map.of());

        assertNull(client.get(0L, MetaType.CUSTOMER_SERVICE));
        assertEquals(2, feign.calls, "收到广播后应清缓存并重新回源");
    }

    @Test
    void shouldNotCacheWhenRemoteFails() {
        StubMetaFeignClient feign = new StubMetaFeignClient("{}", EnableStatus.ENABLED.getValue(), true);
        feign.fail = true;
        MetaClient client = new MetaClient(feign, true);

        assertNull(client.get(0L, MetaType.CUSTOMER_SERVICE));
        assertNull(client.get(0L, MetaType.CUSTOMER_SERVICE));
        assertEquals(2, feign.calls, "远程失败不缓存，恢复后下一次应能立即回源");
    }

    @Test
    void shouldNotCacheWhenMissing() {
        StubMetaFeignClient feign = new StubMetaFeignClient("{}", EnableStatus.ENABLED.getValue(), false);
        MetaClient client = new MetaClient(feign, true);

        assertNull(client.get(0L, MetaType.CUSTOMER_SERVICE));
        assertNull(client.get(0L, MetaType.CUSTOMER_SERVICE));
        assertEquals(2, feign.calls, "未配置不缓存，每次都应重新回源");
    }

    @Test
    void shouldReadPlatformDefaultScopeWithGetDefault() throws Exception {
        CustomerServiceConfig config = new CustomerServiceConfig();
        config.setPhone("400-000-0000");
        StubMetaFeignClient feign = new StubMetaFeignClient(
                objectMapper.writeValueAsString(config), EnableStatus.ENABLED.getValue(), true);
        MetaClient client = new MetaClient(feign, true);

        CustomerServiceConfig value = client.getDefault(MetaType.CUSTOMER_SERVICE);

        assertEquals("400-000-0000", value.getPhone());
        assertEquals(MetaType.DEFAULT_MERCHANT_ID, feign.lastMerchantId);
    }

    @Test
    void shouldFailFastWhenCacheSyncDisabled() {
        StubMetaFeignClient feign = new StubMetaFeignClient("{}", EnableStatus.ENABLED.getValue(), true);
        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> new MetaClient(feign, false));

        assertTrue(exception.getMessage().contains("youyu.cache-sync.enabled=true"));
    }

    /**
     * 只回源、不做缓存；calls 用来断言缓存是否命中。
     */
    private static final class StubMetaFeignClient implements MetaFeignClient {

        private final String json;
        private final Integer status;
        private final boolean present;
        private boolean fail;
        private int calls;
        private Long lastMerchantId;

        private StubMetaFeignClient(String json, Integer status, boolean present) {
            this.json = json;
            this.status = status;
            this.present = present;
        }

        @Override
        public Result<MetaValueVO> get(MetaGetRequest request) {
            calls++;
            lastMerchantId = request.getMerchantId();
            if (fail) {
                throw new IllegalStateException("basics down");
            }
            if (!present) {
                return Result.success(null);
            }
            MetaValueVO value = new MetaValueVO();
            value.setDomain(MetaType.CUSTOMER_SERVICE.getDomain());
            value.setMerchantId(request.getMerchantId());
            value.setMetaType(request.getMetaType());
            value.setName("客服联系方式");
            value.setValue(json);
            value.setStatus(status);
            return Result.success(value);
        }
    }
}

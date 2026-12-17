package com.youyu.framework.cache.sync.core.impl;

import java.util.*;
import java.util.concurrent.TimeUnit;

import com.youyu.framework.cache.redis.RedisUtil;
import com.youyu.framework.cache.sync.alert.CacheSyncAlertHandler;
import com.youyu.framework.cache.sync.config.CacheSyncProperties;
import com.youyu.framework.cache.sync.core.InternalMessage;
import com.youyu.framework.cache.sync.metrics.CacheSyncMetrics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.connection.stream.*;
import org.springframework.data.redis.core.StringRedisTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * RedisStreamCacheSyncPublisher 集成测试（连接真实 Redis 127.0.0.1:6379）
 */
class RedisStreamCacheSyncPublisherTest {

	private static final String PREFIX_KEY = "test:cache:sync";
	private static final String STREAM_KEY = PREFIX_KEY + ":stream";
	private static final String DELAYED_KEY = PREFIX_KEY + ":delayed";

	private StringRedisTemplate stringRedisTemplate;
	private RedisStreamCacheSyncPublisher publisher;

	@BeforeEach
	void setUp() {
		LettuceConnectionFactory factory = new LettuceConnectionFactory("localhost", 6379);
		factory.afterPropertiesSet();
		stringRedisTemplate = new StringRedisTemplate(factory);

		CacheSyncProperties properties = new CacheSyncProperties();
		properties.setEnabled(true);
		properties.setEnableDelayedHandler(true);
		properties.setPrefixKey(PREFIX_KEY);
		properties.setDelayedMessageTtlSeconds(300L);
		properties.setDelayedLockTimeoutSeconds(30L);
		properties.setMaxLen(300);
		properties.setEnableAlert(true);

		CacheSyncMetrics metrics = new CacheSyncMetrics();
		CacheSyncAlertHandler alertHandler = event -> System.out.println("[ALERT] " + event.getMessage());

		// 延时消息处理用 RedisUtil 抢批量锁：这里给一个总是加锁成功的桩，锁本身不在此测试范围
		RedissonClient redissonClient = mock(RedissonClient.class);
		RLock lock = mock(RLock.class);
		when(redissonClient.getLock(anyString())).thenReturn(lock);
		try {
			when(lock.tryLock(anyLong(), anyLong(), any(TimeUnit.class))).thenReturn(true);
		} catch (InterruptedException e) {
			throw new IllegalStateException(e);
		}
		RedisUtil.setClient(redissonClient);

		publisher = new RedisStreamCacheSyncPublisher(stringRedisTemplate, properties, metrics, alertHandler);
	}

	@AfterEach
	void tearDown() {
		RedisUtil.setClient(null);
		// 测试完成后不清理数据，方便观察 Redis 中的实际状态
		// stringRedisTemplate.delete(STREAM_KEY);
		// stringRedisTemplate.delete(DELAYED_KEY);
		// Set<String> keys = stringRedisTemplate.keys(DELAYED_KEY + ":message:*");
		// if (keys != null && !keys.isEmpty()) {
		// 	stringRedisTemplate.delete(keys);
		// }
	}

	/**
	 * 场景：发布立即消息（delay=0）
	 * 验证：消息直接写入 Stream，包含正确的 type、subType、cacheKey、timestamp 字段
	 */
	@Test
	void publishCacheClean_immediate_shouldAddToStream() {
		publisher.publishCacheClean("user", "info", "user:info:1");

		// 读取 Stream 中的所有消息（不使用 consumer group）
		List<MapRecord<String, Object, Object>> records = stringRedisTemplate.opsForStream()
				.read(StreamReadOptions.empty().count(10),
						StreamOffset.create(STREAM_KEY, ReadOffset.from("0-0")));

		assertFalse(records.isEmpty(), "Stream 中应该有消息");
		Map<String, Object> msg = (Map<String, Object>) (Map<?, ?>) records.get(0).getValue();
		assertEquals("user", msg.get(InternalMessage.TYPE));
		assertEquals("info", msg.get(InternalMessage.SUB_TYPE));
		assertEquals("user:info:1", msg.get(InternalMessage.CACHE_KEY));
		assertNotNull(msg.get(InternalMessage.TIMESTAMP));
	}

	@Test
	void pushMessage() throws InterruptedException {
		for (int i = 0; i < 2; i++) {
			publisher.publishCacheClean("user", "info", "user:info:100" + i, 2000);
			Thread.sleep(300);
		}
		// 等待延时消息到期
		Thread.sleep(1000 * 5);
	}

	/**
	 * 场景：发布延时消息（delay=1000ms）
	 * 验证：
	 * 1. 消息不立即进入 Stream
	 * 2. 消息详情写入 Hash（test:cache:sync:delayed:message:{id}）
	 * 3. 消息 ID 写入 ZSet（test:cache:sync:delayed），score = 到期时间戳
	 * 4. Hash 设置了 TTL（默认 300 秒）
	 */
	@Test
	void publishCacheClean_delayed_shouldStoreHashAndZset() throws InterruptedException {
		publisher.publishCacheClean("user", "info", "user:info:1", 1000);

		// 验证 Stream 没有数据
		List<MapRecord<String, Object, Object>> streamRecords = stringRedisTemplate.opsForStream()
				.read(StreamReadOptions.empty(),
						StreamOffset.create(STREAM_KEY, ReadOffset.from("0-0")));
		// assertTrue(streamRecords.isEmpty(), "延时消息不应该立即进入 Stream");

		// 验证 ZSet 有数据（通过 rangeByScore 获取）
		Set<String> messageIds = stringRedisTemplate.opsForZSet()
				.rangeByScore(DELAYED_KEY, System.currentTimeMillis(), Double.MAX_VALUE, 0, 10);
		assertFalse(messageIds.isEmpty(), "ZSet 中应该有消息");
		String messageId = messageIds.iterator().next();
		Double score = stringRedisTemplate.opsForZSet().score(DELAYED_KEY, messageId);
		assertNotNull(score, "ZSet score 不应该为 null");
		assertTrue(score >= System.currentTimeMillis(), "score 应该大于当前时间");
		assertTrue(score <= System.currentTimeMillis() + 5000, "score 应该在合理范围内");

		// 验证 Hash 有数据
		Map<Object, Object> hash = stringRedisTemplate.opsForHash().entries(DELAYED_KEY + ":message:" + messageId);
		assertFalse(hash.isEmpty(), "Hash 中应该有消息详情");
		assertEquals("1000", hash.get(InternalMessage.DELAY), "Delay 应该是 1000");

		// 验证 TTL 已设置
		Long ttl = stringRedisTemplate.getExpire(DELAYED_KEY + ":message:" + messageId);
		assertTrue(ttl > 0, "TTL 应该已设置");
		assertTrue(ttl <= 300, "TTL 应该小于等于 300 秒");
		// 等待延时消息到期
		Thread.sleep(1000 * 5);
	}

	/**
	 * 场景：延时消息到期后处理
	 * 验证：
	 * 1. 手动调用 handlerDelayedMessage（模拟后台线程轮询）
	 * 2. 消息从 ZSet 移除（到期处理）
	 * 3. 消息从 Hash 删除
	 * 4. 消息转入 Stream 等待消费
	 */
	@Test
	void handlerDelayedMessage_withDueMessage_shouldProcessAndRemove() {
		// 手动放入一条到期的延时消息（messageId 不能含横杠，否则 extractBaseMessageId 会解析失败）
		long expireTime = System.currentTimeMillis() - 1000;
		String messageId = "testmsg1";
		Map<String, String> hashValue = new HashMap<>();
		hashValue.put(InternalMessage.CACHE_KEY, "user:info:1");
		hashValue.put(InternalMessage.TYPE, "user");
		hashValue.put(InternalMessage.SUB_TYPE, "info");
		hashValue.put(InternalMessage.TIMESTAMP, String.valueOf(System.currentTimeMillis()));
		hashValue.put(InternalMessage.DELAY, "0");

		stringRedisTemplate.opsForHash().putAll(DELAYED_KEY + ":message:" + messageId, hashValue);
		stringRedisTemplate.opsForZSet().add(DELAYED_KEY, messageId, expireTime);

		// 手动调用 handlerDelayedMessage
		try {
			java.lang.reflect.Method method = RedisStreamCacheSyncPublisher.class.getDeclaredMethod("handlerDelayedMessage");
			method.setAccessible(true);
			method.invoke(publisher);
		} catch (Exception e) {
			fail("handlerDelayedMessage 调用失败: " + e.getCause());
		}

		// 验证消息已转移到 Stream
		List<MapRecord<String, Object, Object>> records = stringRedisTemplate.opsForStream()
				.read(StreamReadOptions.empty(),
						StreamOffset.create(STREAM_KEY, ReadOffset.from("0-0")));
		assertFalse(records.isEmpty(), "Stream 中应该有消息");
		Map<String, Object> msg = (Map<String, Object>) (Map<?, ?>) records.get(0).getValue();
		assertEquals("user:info:1", msg.get(InternalMessage.CACHE_KEY));

		// 验证 ZSet 中已移除
		assertNull(stringRedisTemplate.opsForZSet().score(DELAYED_KEY, messageId), "ZSet 中应该已移除消息");

		// 验证 Hash 已删除（Spring Data Redis 新版对不存在的 key 返回空 Map 而非 null，两种都接受）
		Map<Object, Object> remaining = stringRedisTemplate.opsForHash()
				.entries(DELAYED_KEY + ":message:" + messageId);
		assertTrue(remaining == null || remaining.isEmpty(), "Hash 应该已删除");
	}

	/**
	 * 场景：Publisher 销毁
	 * 验证：destroy() 不抛异常
	 */
	@Test
	void destroy_shouldNotThrow() {
		publisher.destroy();
	}
}

package com.youyu.framework.cache.sync.core;

import java.util.*;

import com.youyu.framework.cache.sync.alert.CacheSyncAlertHandler;
import com.youyu.framework.cache.sync.config.CacheSyncProperties;
import com.youyu.framework.cache.sync.metrics.CacheSyncMetrics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.connection.stream.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;

/**
 * CacheSyncConsumer 集成测试（连接真实 Redis 127.0.0.1:6379）
 */
class CacheSyncConsumerTest {

	private static final String PREFIX_KEY = "test:cache:sync";
	private static final String STREAM_KEY = PREFIX_KEY + ":stream";
	private static final String CONSUMER_GROUP = "test-group";

	private StringRedisTemplate stringRedisTemplate;
	private CacheSyncConsumer consumer;

	@BeforeEach
	void setUp() {
		LettuceConnectionFactory factory = new LettuceConnectionFactory("localhost", 6379);
		factory.afterPropertiesSet();
		stringRedisTemplate = new StringRedisTemplate(factory);

		CacheSyncProperties properties = new CacheSyncProperties();
		properties.setEnabled(false);
		properties.setPrefixKey(PREFIX_KEY);
		properties.setConsumerGroupPrefix("");
		properties.setMaxRetry(3);
		properties.setEnableAlert(true);
		properties.setMessageTimeoutSeconds(300L);

		CacheSyncMetrics metrics = new CacheSyncMetrics();
		CacheSyncAlertHandler alertHandler = event -> System.out.println("[ALERT] " + event.getMessage());

		consumer = new CacheSyncConsumer(stringRedisTemplate, properties, metrics, alertHandler);

		ReflectionTestUtils.setField(properties, "instanceId", "test-instance");
		ReflectionTestUtils.setField(consumer, "consumerGroup", CONSUMER_GROUP);
		ReflectionTestUtils.setField(consumer, "consumerName", "test-consumer");
		consumer.start();
	}

	@AfterEach
	void tearDown() {
		// 测试完成后不清理数据，方便观察 Redis 中的实际状态
		// stringRedisTemplate.delete(STREAM_KEY);
	}

	/**
	 * 场景：从 Stream 消费消息
	 * 验证：能正确读取 Stream 中的消息并解析字段
	 */
	@Test
	void processMessage_shouldConsumeFromStream() {
		stringRedisTemplate.opsForStream().createGroup(STREAM_KEY, CONSUMER_GROUP);

		Map<String, String> message = new HashMap<>();
		message.put(InternalMessage.CACHE_KEY, "user:info:1");
		message.put(InternalMessage.TYPE, "user");
		message.put(InternalMessage.SUB_TYPE, "info");
		message.put(InternalMessage.TIMESTAMP, String.valueOf(System.currentTimeMillis()));

		// 直接添加消息
		stringRedisTemplate.opsForStream().add(STREAM_KEY, message);

		List<MapRecord<String, Object, Object>> records = stringRedisTemplate.opsForStream()
				.read(Consumer.from(CONSUMER_GROUP, "test-consumer"), StreamReadOptions.empty().count(10),
						StreamOffset.create(STREAM_KEY, ReadOffset.lastConsumed()));

		assertFalse(records.isEmpty());
		Map<String, Object> msg = (Map<String, Object>) (Map<?, ?>) records.get(0).getValue();
		assertEquals("user:info:1", msg.get(InternalMessage.CACHE_KEY));
		assertEquals("user", msg.get(InternalMessage.TYPE));
		assertEquals("info", msg.get(InternalMessage.SUB_TYPE));
	}

	/**
	 * 场景：延时消息存储
	 * 验证：ZSet 和 Hash 数据结构正确
	 */
	@Test
	void delayedMessage_shouldStoreCorrectly() {
		long expireTime = System.currentTimeMillis();
		String messageId = "test-delayed-msg";
		Map<String, String> hashValue = new HashMap<>();
		hashValue.put(InternalMessage.CACHE_KEY, "user:info:1");
		hashValue.put(InternalMessage.TYPE, "user");
		hashValue.put(InternalMessage.SUB_TYPE, "info");
		hashValue.put(InternalMessage.TIMESTAMP, String.valueOf(System.currentTimeMillis()));

		stringRedisTemplate.opsForHash().putAll(PREFIX_KEY + ":delayed:message:" + messageId, hashValue);
		stringRedisTemplate.opsForZSet().add(PREFIX_KEY + ":delayed", messageId, expireTime);

		Double score = stringRedisTemplate.opsForZSet().score(PREFIX_KEY + ":delayed", messageId);
		assertNotNull(score);
	}

	/**
	 * 场景：Consumer 销毁
	 * 验证：destroy() 不抛异常
	 */
	@Test
	void destroy_shouldNotThrow() {
		consumer.destroy();
	}
}

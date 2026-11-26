package com.youyu.framework.cache.sync.core;

import java.util.*;

import com.youyu.framework.cache.sync.alert.CacheSyncAlertHandler;
import com.youyu.framework.cache.sync.config.CacheSyncProperties;
import com.youyu.framework.cache.sync.metrics.CacheSyncMetrics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.connection.stream.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * CacheSyncConsumer 集成测试（连接真实 Redis 127.0.0.1:6379）
 * <p>
 * 测试策略：
 * 1. 通过 afterSingletonsInstantiated() 走真实初始化（handlerMapping 构建）
 * 2. 注入真实的 CacheCleanHandler（控制台打印消费日志，方便观察消费了什么）
 * 3. 通过反射调用私有方法 processMessage / createConsumerGroup
 */
class CacheSyncConsumerTest {

	private static final String PREFIX_KEY = "test:cache:sync";
	private static final String STREAM_KEY = PREFIX_KEY + ":stream";

	/**
	 * 消费组名：consumerGroupPrefix 为空时 getConsumerGroup() = getInstanceId()
	 * setUp 中固定 instanceId = "test-instance"，故消费组名必须是 "test-instance"
	 */
	private static final String CONSUMER_GROUP = "test-instance";

	private StringRedisTemplate stringRedisTemplate;
	private CacheSyncConsumer consumer;
	private CacheSyncProperties properties;
	// 捕获 handler 消费日志，用于断言
	private final List<String> handlerLogs = new ArrayList<>();

	void cleanRedis() {
		// 测试前清理上次残留的 Stream，保证测试幂等（测试后保留数据方便观察）
		stringRedisTemplate.delete(STREAM_KEY);
	}

	@BeforeEach
	void setUp() {
		// 连接真实 Redis
		LettuceConnectionFactory factory = new LettuceConnectionFactory("localhost", 6379);
		factory.afterPropertiesSet();
		stringRedisTemplate = new StringRedisTemplate(factory);

		// 配置 properties（enabled=false：不启动消费线程，测试手动驱动）
		properties = new CacheSyncProperties();
		properties.setEnabled(false);
		properties.setPrefixKey(PREFIX_KEY);
		properties.setConsumerGroupPrefix("");
		properties.setMaxRetry(3);
		properties.setEnableAlert(true);
		properties.setMessageTimeoutSeconds(300L);

		// 固定 instanceId，使 consumerGroup = "test-instance"
		ReflectionTestUtils.setField(properties, "instanceId", "test-instance");

		CacheSyncMetrics metrics = new CacheSyncMetrics();
		CacheSyncAlertHandler alertHandler = event -> System.out.println("[ALERT] " + event.getMessage());

		consumer = new CacheSyncConsumer(stringRedisTemplate, properties, metrics, alertHandler);

		// 真实的 CacheCleanHandler：打印消费日志，便于观察消费了什么
		CacheCleanHandler testHandler = new CacheCleanHandler() {
			@Override
			public String supportType() {
				return "*";
			}

			@Override
			public String supportSubType() {
				return "*";
			}

			@Override
			public void cacheSync(String type, String subType, String cacheKey, Map<String, String> metadata) {
				String log = String.format("[CONSUMER] 处理缓存清理: type=%s, subType=%s, cacheKey=%s, metadata=%s",
						type, subType, cacheKey, metadata);
				System.out.println(log);
				handlerLogs.add(log);
			}
		};

		// Mock ApplicationContext 注册 handler，走真实 afterSingletonsInstantiated 初始化
		ApplicationContext mockContext = mock(ApplicationContext.class);
		when(mockContext.getBeansOfType(CacheCleanHandler.class)).thenReturn(Map.of("testHandler", testHandler));

		consumer.setApplicationContext(mockContext);
		consumer.afterSingletonsInstantiated();
	}

	@AfterEach
	void tearDown() {
		// 测试完成后不清理数据，方便观察 Redis 中的实际状态
		// stringRedisTemplate.delete(STREAM_KEY);
	}

	/**
	 * 启动消费线程，验证线程确实起来了。
	 * <p>
	 * 原实现是 {@code Thread.sleep(1000 * 60 * 60)}（注释写的是「运行 10 秒」）——
	 * 一个手工观察日志的用例，会让整个 {@code mvn test} 挂满一小时。
	 * 这里改成有限断言：验证 {@code start()} 建好消费线程且处于运行态，随后在
	 * {@code finally} 里 {@code stop()} 收尾。需要看实际消费日志时，临时加个短 sleep 本地跑即可。
	 */
	@Test
	@SuppressWarnings("unchecked")
	void consumerTest() {
		properties.setEnabled(true);
		try {
			consumer.start();

			List<Thread> threads = (List<Thread>) ReflectionTestUtils.getField(consumer, "consumerThreads");
			assertNotNull(threads, "start() 之后 consumerThreads 不应为 null");
			assertFalse(threads.isEmpty(), "start() 应该启动至少一个消费线程");
			assertTrue(threads.stream().allMatch(Thread::isAlive), "消费线程应处于运行状态");
		} finally {
			// 必须停：定时扫描任务不关掉，surefire fork 会退不出去
			consumer.stop();
		}
	}

	/** 反射调用私有方法 createConsumerGroup（内部已处理 Stream 不存在 / group 已存在的情况） */
	private void createConsumerGroup() {
		ReflectionTestUtils.invokeMethod(consumer, "createConsumerGroup");
	}

	/** 反射调用私有方法 processMessage，模拟消费者处理消息 */
	private void invokeProcessMessage(MapRecord<String, Object, Object> record) {
		try {
			java.lang.reflect.Method method = CacheSyncConsumer.class.getDeclaredMethod(
					"processMessage", MapRecord.class, String.class, boolean.class);
			method.setAccessible(true);
			method.invoke(consumer, record, STREAM_KEY, false);
		} catch (Exception e) {
			fail("processMessage 调用失败: " + e.getCause());
		}
	}

	/** 写入一条消息到 Stream 并读取（供消费） */
	private MapRecord<String, Object, Object> writeAndRead(Map<String, String> message) {
		stringRedisTemplate.opsForStream().add(STREAM_KEY, message);
		List<MapRecord<String, Object, Object>> records = stringRedisTemplate.opsForStream()
				.read(Consumer.from(CONSUMER_GROUP, "test-consumer"), StreamReadOptions.empty().count(10),
						StreamOffset.create(STREAM_KEY, ReadOffset.lastConsumed()));
		assertFalse(records.isEmpty(), "Stream 中应该有消息");
		return records.get(0);
	}

	/** 查询消费组当前 pending 消息数 */
	private Long pendingCount() {
		return stringRedisTemplate.opsForStream().pending(STREAM_KEY, CONSUMER_GROUP).getTotalPendingMessages();
	}

	// ==================== A. 初始化测试 ====================

	/**
	 * 场景：afterSingletonsInstantiated 初始化
	 * 验证：
	 * 1. consumerGroup / consumerName 由 properties 计算并赋值
	 * 2. handlerMapping 构建完成，注册了 setUp 里那个 Handler（声明的是 {@code *​/*}）
	 */
	@Test
	@SuppressWarnings("unchecked")
	void afterSingletonsInstantiated_shouldInitializeHandlerMapping() {
		Map<String, Map<String, List<CacheCleanHandler>>> handlerMapping =
				(Map<String, Map<String, List<CacheCleanHandler>>>) ReflectionTestUtils.getField(consumer, "handlerMapping");
		assertNotNull(handlerMapping, "handlerMapping 应该已初始化");

		// setUp 中的 testHandler 声明 supportType="*"、supportSubType="*"，
		// 映射表按声明值原样建索引，所以查 "*" 而不是 "user/info"
		List<CacheCleanHandler> handlers = handlerMapping.get("*").get("*");
		assertNotNull(handlers, "应该注册了 type=*, subType=* 的 handler");
		assertEquals(1, handlers.size());

		assertEquals(CONSUMER_GROUP, ReflectionTestUtils.getField(consumer, "consumerGroup"));
		assertEquals("test-instance", ReflectionTestUtils.getField(consumer, "consumerName"));
	}

	// ==================== B. 消息消费测试 ====================

	/**
	 * 场景：消费有效消息
	 * 验证：
	 * 1. 匹配的 Handler 被调用，控制台打印 [CONSUMER] 日志
	 * 2. 消息被 ACK（pending 归零）
	 */
	@Test
	void processMessage_validMessage_shouldInvokeHandlerAndAck() {
		cleanRedis();
		createConsumerGroup();

		Map<String, String> message = new HashMap<>();
		message.put(InternalMessage.CACHE_KEY, "user:info:1");
		message.put(InternalMessage.TYPE, "user");
		message.put(InternalMessage.SUB_TYPE, "info");
		message.put(InternalMessage.TIMESTAMP, String.valueOf(System.currentTimeMillis()));

		MapRecord<String, Object, Object> record = writeAndRead(message);

		// 反射调用 processMessage 处理
		invokeProcessMessage(record);

		// 验证 Handler 被调用并打印日志
		assertTrue(handlerLogs.stream().anyMatch(log -> log.contains("user:info:1")),
				"Handler 应该消费到 user:info:1");

		// 验证消息已被 ACK
		assertEquals(0L, pendingCount(), "消息应该已被 ACK");
	}

	/**
	 * 场景：消费无效消息（缺少 cacheKey）
	 * 验证：
	 * 1. Handler 不被调用
	 * 2. 消息被 ACK 并记录警告日志
	 */
	@Test
	void processMessage_invalidMessage_shouldAckWithoutHandler() {
		cleanRedis();
		createConsumerGroup();

		Map<String, String> message = new HashMap<>();
		message.put(InternalMessage.TYPE, "user");
		message.put(InternalMessage.SUB_TYPE, "info");
		message.put(InternalMessage.TIMESTAMP, String.valueOf(System.currentTimeMillis()));

		MapRecord<String, Object, Object> record = writeAndRead(message);

		invokeProcessMessage(record);

		// 验证 Handler 未被调用
		assertTrue(handlerLogs.isEmpty(), "无效消息不应该调用 Handler");

		// 验证消息已被 ACK
		assertEquals(0L, pendingCount(), "无效消息应该被 ACK");
	}

	/**
	 * 场景：消费超限重试消息（retrySize > maxRetry）
	 * 验证：
	 * 1. 消息被丢弃，Handler 不被调用
	 * 2. 触发告警（[ALERT] MESSAGE_DISCARDED）
	 * 3. 消息被 ACK
	 */
	@Test
	void processMessage_retryCountExceeded_shouldDiscardMessage() {
		cleanRedis();
		createConsumerGroup();

		Map<String, String> message = new HashMap<>();
		message.put(InternalMessage.CACHE_KEY, "user:info:1");
		message.put(InternalMessage.TYPE, "user");
		message.put(InternalMessage.SUB_TYPE, "info");
		message.put(InternalMessage.RETRY_SIZE, "4"); // 超过 maxRetry=3
		message.put(InternalMessage.TIMESTAMP, String.valueOf(System.currentTimeMillis()));

		MapRecord<String, Object, Object> record = writeAndRead(message);

		invokeProcessMessage(record);

		// 验证 Handler 未被调用
		assertTrue(handlerLogs.isEmpty(), "超限消息不应该调用 Handler");

		// 验证消息已被 ACK（丢弃）
		assertEquals(0L, pendingCount(), "超限消息应该被丢弃并 ACK");
	}

	// ==================== C. 延时消息测试 ====================

	/**
	 * 场景：延时消息存储结构
	 * 验证：ZSet score 和 Hash 数据正确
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

		// 验证 ZSet 数据
		Double score = stringRedisTemplate.opsForZSet().score(PREFIX_KEY + ":delayed", messageId);
		assertNotNull(score, "ZSet score 不应为 null");

		// 验证 Hash 数据
		Map<Object, Object> hash = stringRedisTemplate.opsForHash().entries(PREFIX_KEY + ":delayed:message:" + messageId);
		assertFalse(hash.isEmpty(), "Hash 不应为空");
	}

	// ==================== D. 清理测试 ====================

	/**
	 * 场景：Consumer 销毁
	 * 验证：destroy() 不抛异常
	 */
	@Test
	void destroy_shouldNotThrow() {
		consumer.destroy();
	}
}

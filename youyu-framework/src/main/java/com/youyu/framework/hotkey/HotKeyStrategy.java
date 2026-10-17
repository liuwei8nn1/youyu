package com.youyu.framework.hotkey;

/**
 * 热 key 探测与缓存读取的三种使用策略，用于 {@link HotKeyDetector#read} 决定控制流。
 * <p>
 * 三种策略的差别本质是「探测点放在哪」：
 * <ul>
 *     <li>{@link #HIT_SHORT_CIRCUIT} —— 探测穿透某层缓存的压力；</li>
 *     <li>{@link #RECORD_ALWAYS} —— 探测 key 的总访问热度；</li>
 *     <li>{@link #SELECTIVE_CACHE} —— 冷热分离，只有热 key 才走缓存层。</li>
 * </ul>
 */
public enum HotKeyStrategy {

	/** 命中短路：先查缓存，未命中才计数并回源。测「穿透压力」，要求本地缓存 TTL ≤ 窗口。 */
	HIT_SHORT_CIRCUIT,

	/** 命中照常：每次请求都计数（测总访问热度），命中缓存直接返回。 */
	RECORD_ALWAYS,

	/** 选择性缓存：判热后才查缓存，冷 key 直接回源、不写缓存。 */
	SELECTIVE_CACHE
}
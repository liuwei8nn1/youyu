package com.youyu.framework.hotkey;

import java.util.function.LongSupplier;

/**
 * 固定窗口计数器（双窗口加权）。
 * <p>
 * 纯固定窗口在窗口边界处会漏判跨窗口的持续热点，这里引入「上一个窗口计数」做边界加权：
 * 加权和 = 当前窗口计数 + 上一个窗口计数 × (1 - 窗口内已流逝比例)。
 * 窗口刚切换时上一窗口权重接近 1，窗口快结束时权重接近 0，从而覆盖跨边界持续热点。
 */
public class FixedWindowCounter {

	/** 统计窗口长度（秒） */
	private final int windowSeconds;
	/** 统计窗口长度（毫秒） */
	private final long windowMillis;
	private final LongSupplier nowSupplier;
	private final Object lock = new Object();

	/** 当前窗口起点（毫秒时间戳） */
	private long windowStart;
	/** 当前窗口计数 */
	private long count;
	/** 上一个窗口计数，用于边界加权 */
	private long prevCount;

	public FixedWindowCounter(int windowSeconds) {
		this(windowSeconds, System::currentTimeMillis);
	}

	/** 包可见构造器：注入时间源，便于测试边界加权逻辑。 */
	FixedWindowCounter(int windowSeconds, LongSupplier nowSupplier) {
		this.windowSeconds = windowSeconds;
		this.windowMillis = (long) windowSeconds * 1000;
		this.nowSupplier = nowSupplier;
	}

	/**
	 * 累加一次访问，返回窗口内的加权估算值。
	 * <p>
	 * 加权公式：{@code count + prevCount × (1 - elapsed / windowMillis)}
	 * <ul>
	 *     <li>elapsed 是当前窗口内已流逝的毫秒数；</li>
	 *     <li>窗口刚切换时 elapsed ≈ 0，prevCount 几乎全量生效；</li>
	 *     <li>窗口快结束时 elapsed ≈ windowMillis，prevCount 权重趋近 0；</li>
	 *     <li>这样既可跨窗口平滑衔接，又不把上一窗口的历史计数无限带入。</li>
	 * </ul>
	 */
	public long incrementAndSum() {
		// 当前毫秒时间戳（通过注入的时间源获取，默认是系统时间）
		long now = nowSupplier.getAsLong();
		// 归一化到当前固定窗口的起点：窗口以 windowMillis 为步长整段对齐，
		// 例如 windowMillis=5000、now=6200 → currentWindowStart=5000
		long currentWindowStart = (now / windowMillis) * windowMillis;

		synchronized (lock) {
			// 时间已滑入下一个窗口：把「当前窗口计数」交接为「上一个窗口计数」，
			// 然后把当前窗口清零开始重新统计
			if (windowStart != currentWindowStart) {
				prevCount = count;
				windowStart = currentWindowStart;
				count = 0L;
			}
			// 当前窗口计数 +1
			count++;

			// 当前窗口内已流逝的毫秒数，用于计算上一窗口计数的衰减权重
			long elapsed = now - currentWindowStart;
			// 上一窗口权重：窗口刚切换为 1.0，随 elapsed 线性降至 0.0
			double prevWeight = 1.0 - (double) elapsed / windowMillis;
			// 加权和 = 当前窗口计数 + 上一窗口计数的衰减部分（截断取整）
			return count + (long) (prevCount * prevWeight);
		}
	}

	public int getWindowSeconds() {
		return windowSeconds;
	}
}
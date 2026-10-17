package com.youyu.framework.datasource.mybatis;

import java.util.Collections;
import java.util.List;
import java.util.function.*;

import com.alibaba.fastjson2.annotation.JSONField;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.youyu.common.util.CollectionUtil;
import com.youyu.framework.context.web.util.SpringUtil;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.BeanUtils;

/**
 *
 * @author LiuWei
 * @since 2026/9/2
 */
@JsonIgnoreProperties({"optimizeJoinOfCountSql","countId"})
public class Page <T> extends com.baomidou.mybatisplus.extension.plugins.pagination.PageDTO<T> {

	public static final Long DEFAULT_MAX_LIMIT = 1000L;

	/** 当属性 <code>size</code> 为此值时，则表示不限制每页显示记录数 */
	public static final int SIZE_SKIP_LIMIT = -1;

	public Long offset;
	@Nullable
	private transient LongSupplier lazyTotalCounter;

	public Page() {
	}

	public Page(long current, long size) {
		super(current, size);
	}

	public Page(long current, long size, long total) {
		super(current, size, total);
	}

	public List<T> getList() {
		return this.getRecords();
	}

	public Page<T> setList(List<T> list) {
		this.setRecords(list);
		return this;
	}

	public static long[] adjustWithOffsetAndLimit(long current, long size, long defaultSize) {
		long adjustCurrent = Math.max(current, 1L);
		long adjustSize = size < 1 ? defaultSize : size;
		long offset;
		if (size == SIZE_SKIP_LIMIT) {
			offset = 0;
			adjustSize = size;
		} else {
			offset = (adjustCurrent - 1) * adjustSize;
		}
		return new long[] { adjustCurrent, offset, adjustSize };
	}

	/** 这个方法仅限 MyBatisPlus 内部调用 */
	@Deprecated
	public void initRecords(List<T> records) {
		this.setRecords(records);
		LongSupplier counter = lazyTotalCounter;
		if (counter != null) {
			this.initTotal(counter);
			this.lazyTotalCounter = null; // 立即清空，避免重复初始化
		}
	}

	@SuppressWarnings("unchecked")
	public <E> Page<E> castList(List<E> list) {
		this.setRecords((List<T>) list);
		return (Page<E>) this;
	}

	/**
	 * 只有在 分页数据 为空（ {@link #empty()}）时才能调用此方法进行泛型擦除，否则可能会触发类型转换异常
	 */
	@SuppressWarnings("unchecked")
	public <E> Page<E> castType() {
		return (Page<E>) this;
	}

	public void lazyTotalCounter(@Nullable LongSupplier totalCounter) {
		this.lazyTotalCounter = totalCounter;
	}

	/**
	 * 手动初始化 总记录数
	 */
	public void initTotal(LongSupplier totalCounter) {
		final int listSize = CollectionUtil.size(this.getRecords());
		// 当本页记录数 小于 分页数时，满足某些条件，可以直接计算出总数
		if (listSize < this.getSize() && (this.getCurrent() == 1 || listSize > 0)) {
			this.setTotal(listSize + getSize() * (this.getCurrent() - 1));
			if (SpringUtil.log.isDebugEnabled()) {
				SpringUtil.log.debug("自动计算的 COUNT(*) = {}", getTotal());
			}
		} else {
			setTotal(totalCounter.getAsLong());
		}
	}

	@Override
	public boolean hasNext() {
		final int listSize = CollectionUtil.size(this.getRecords());
		final long total = getTotal();
		return listSize > 0 && listSize >= this.getSize() // 兼容手动添加推荐位数据的场景
				&& (total == 0 || Math.max(this.getCurrent(), 1) * Math.max(this.getSize(), 1) < total);
	}

	/** 分页数据是否为空 */
	public boolean empty() {
		return CollectionUtil.size(this.getRecords()) == 0;
	}

	/** 用于对外输出 */
	public boolean isHasNext() {
		return hasNext();
	}

	@Override
	public long offset() {
		return offset != null ? offset : super.offset();
	}

	@Override
	public <R> Page<R> convert(Function<? super T, ? extends R> mapper) {
		return transform(mapper);
	}

	@SuppressWarnings("unchecked")
	public <E> Page<E> transform(final Function<? super T, ? extends E> handler) {
		CollectionUtil.replaceValues(getList(), handler);
		return (Page<E>) this;
	}

	@SuppressWarnings("unchecked")
	public <E> Page<E> transformAndCopy(final Supplier<? extends E> handler) {
		CollectionUtil.replaceValues(getList(), t -> {
			E val = handler.get();
			BeanUtils.copyProperties(t, val);
			return val;
		});
		return (Page<E>) this;
	}

	/**
	 * 基于 包含全部数据的集合 构造一个 指定分页 的分页对象
	 */
	public static <T> Page<T> ofAll(@Nullable List<T> all, long current, long size) {
		return new Page<T>(current, size).fromAll(all);
	}

	/**
	 * 基于 包含全部数据的集合 构造一个 指定分页 的分页对象
	 */
	public Page<T> fromAll(@Nullable List<T> all) {
		final int total = CollectionUtil.size(all);
		this.setTotal(total);
		int size = (int) this.getSize();
		if (size == SIZE_SKIP_LIMIT || total == 0) {
			this.setRecords(all);
		} else {
			final int offset = (int) (Math.max(this.getCurrent() - 1, 0) * (size = size < 1 ? 10 : size));
			this.setRecords(total > offset
					? all.subList(offset, Math.min(offset + size, total))
					: Collections.emptyList());
		}
		return this;
	}

	@JSONField(serialize = false)
	@JsonIgnore
	@Override
	public List<T> getRecords() {
		return super.getRecords();
	}

	@JSONField(serialize = false)
	@JsonIgnore
	@Override
	public boolean isSearchCount() {
		return super.isSearchCount();
	}

	@Override
	public boolean searchCount() {
		return this.getSize() != SIZE_SKIP_LIMIT && super.searchCount();
	}

	@JSONField(serialize = false)
	@JsonIgnore
	@Override
	public boolean isOptimizeCountSql() {
		return super.isOptimizeCountSql();
	}

	@JSONField(serialize = false)
	@JsonIgnore
	@Override
	public List<com.baomidou.mybatisplus.core.metadata.OrderItem> getOrders() {
		return super.getOrders();
	}

	@JSONField(serialize = false)
	@JsonIgnore
	@Override
	public Long getMaxLimit() {
		return super.getMaxLimit();
	}

	public Page<T> withDefaultMaxLimit() {
		this.setMaxLimit(DEFAULT_MAX_LIMIT);
		return this;
	}

	@Override
	public Long maxLimit() {
		return this.getSize() == SIZE_SKIP_LIMIT ? null : getMaxLimit();
	}

	@Override
	public long getTotal() {
		return super.getTotal() == 0L && this.getSize() == SIZE_SKIP_LIMIT ? CollectionUtil.size(getRecords()) : super.getTotal();
	}

}

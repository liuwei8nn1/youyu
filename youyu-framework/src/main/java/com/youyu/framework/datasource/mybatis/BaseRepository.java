package com.youyu.framework.datasource.mybatis;

import java.io.Serializable;
import java.util.Collection;
import java.util.List;

import com.baomidou.mybatisplus.core.conditions.Wrapper;

public interface BaseRepository<T, K extends Serializable> {

	/**
	 * 根据主键ID获取对应的实体数据
	 */
	T get(K id);

	/**
	 * 获取任意一个实体数据
	 */
	T getAny();

	/**
	 * 根据 ID 查询对应的实体数据，并同时添加更新排它锁
	 */
	T getByIdForUpdate(K id);

	/**
	 * 根据主键ID数组获取对应的实体数据集合
	 */
	@SuppressWarnings("unchecked")
	List<T> findByIds(K... ids);

	/**
	 * 根据主键ID集合获取对应的实体数据集合
	 */
	List<T> findByIds(Collection<K> ids);

	/**
	 * 修改对应实体数据
	 */
	int update(T entity, Wrapper<T> updateWrapper);

	/**
	 * 根据主键ID数组修改对应的实体数据
	 */
	int update(T entity);

	/**
	 * 按主键更新，且要求「恰好命中一行」
	 * <p>
	 * 给带 {@code @Version} 的实体用：版本不匹配时影响行数为 0，必须让调用方感知，
	 * 不能像 {@link #update(Object)} 那样静默返回 0（调用方普遍不看返回值，丢了更新也没人知道）。
	 * <p>
	 * 实体未带版本号时退化为普通按主键更新，此时 0 行意味着行已被删除，同样按冲突处理。
	 *
	 * @param entity 待更新实体（必须带主键）
	 * @throws com.youyu.common.exception.BusinessFaultException 影响行数为 0（版本不匹配或行已不存在）
	 */
	void updateChecked(T entity);

}

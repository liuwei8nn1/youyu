package com.youyu.user.impl.application.export;

import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.framework.export.provider.ExportDataProvider;
import com.youyu.user.impl.domain.dto.UserQueryDTO;
import com.youyu.user.impl.domain.model.UserProfile;
import com.youyu.user.impl.domain.repository.UserProfileRepository;

/**
 * 用户资料导出数据源。
 * <p>
 * 采用 {@link com.youyu.framework.export.provider.ExportFetchMode#OFFSET} 模式分页取数。
 * 当前数据量小直接用 offset 分页；若未来出现深分页瓶颈，
 * 可改为 {@code CURSOR}：在 fetchNextBatch 里用 lastRow 的 id 做 {@code WHERE id > ?} 游标优化。
 */
public class UserProfileExportProvider implements ExportDataProvider<UserProfile> {

    private final UserQueryDTO query;
    private final UserProfileRepository repository;

    public UserProfileExportProvider(UserQueryDTO query, UserProfileRepository repository) {
        this.query = query;
        this.repository = repository;
    }

    @Override
    public long count() {
        return repository.count(query);
    }

    @Override
    public Page<UserProfile> fetchNextBatch(long pageNum, int pageSize, UserProfile lastRow) {
        Page<Object> page = new Page<>(pageNum, pageSize);
        return repository.list(page, query);
    }
}
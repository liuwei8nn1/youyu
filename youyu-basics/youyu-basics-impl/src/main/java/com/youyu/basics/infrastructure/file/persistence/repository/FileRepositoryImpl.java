package com.youyu.basics.infrastructure.file.persistence.repository;

import java.util.Collection;
import java.util.List;

import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.youyu.basics.domain.file.FileState;
import com.youyu.basics.domain.file.model.File;
import com.youyu.basics.domain.file.repository.FileRepository;
import com.youyu.basics.infrastructure.file.persistence.converter.FileDOConverter;
import com.youyu.basics.infrastructure.file.persistence.entity.FileDO;
import com.youyu.basics.infrastructure.file.persistence.mapper.FileMapper;
import com.youyu.common.util.CollectionUtil;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import org.springframework.stereotype.Repository;

/**
 * 文件仓储实现：DO ↔ 领域模型互转隔离在 persistence 层。
 * <p>
 * 默认查询全部带 {@code state = PUBLISHED}：PENDING 记录的目标路径虽然已算好，
 * 但文件还在临时区，若漏到业务侧会拼出 404 链接。
 */
@Repository
public class FileRepositoryImpl extends com.baomidou.mybatisplus.extension.service.impl.ServiceImpl<FileMapper, FileDO>
        implements FileRepository {

    @Override
    public boolean save(File file) {
        return super.save(FileDOConverter.INSTANCE.toDO(file));
    }

    @Override
    public File findById(Long fileId) {
        if (fileId == null) {
            return null;
        }
        FileDO fileDO = getOne(new SmartQueryWrapper<FileDO>()
                .eq(FileDO.ID, fileId)
                .eq(FileDO.STATE, FileState.PUBLISHED), false);
        return FileDOConverter.INSTANCE.toModel(fileDO);
    }

    @Override
    public List<File> findByIds(Collection<Long> fileIds) {
        if (fileIds == null || fileIds.isEmpty()) {
            return List.of();
        }
        return CollectionUtil.toList(list(new SmartQueryWrapper<FileDO>()
                        .in(FileDO.ID, fileIds)
                        .eq(FileDO.STATE, FileState.PUBLISHED)),
                FileDOConverter.INSTANCE::toModel);
    }

    @Override
    public File findByIdIncludePending(Long fileId) {
        if (fileId == null) {
            return null;
        }
        FileDO fileDO = getById(fileId);
        return FileDOConverter.INSTANCE.toModel(fileDO);
    }

    @Override
    public boolean publish(Long fileId, long actualSize) {
        // 条件里带 state = PENDING：已发布过的记录不重复更新，天然幂等
        return update(null, new UpdateWrapper<FileDO>()
                .eq(FileDO.ID, fileId)
                .eq(FileDO.STATE, FileState.PENDING)
                .set(FileDO.STATE, FileState.PUBLISHED)
                .set(FileDO.FILE_SIZE, actualSize)
                .set(FileDO.EXPIRE_AT, null));
    }

    @Override
    public boolean renewExpire(Long fileId, long expireAt) {
        return update(null, new UpdateWrapper<FileDO>()
                .eq(FileDO.ID, fileId)
                .eq(FileDO.STATE, FileState.PENDING)
                .set(FileDO.EXPIRE_AT, expireAt));
    }

    @Override
    public long countActivePending(Long ownerUserId, long nowSeconds) {
        if (ownerUserId == null) {
            return 0;
        }
        return count(new SmartQueryWrapper<FileDO>()
                .eq(FileDO.OWNER_USER_ID, ownerUserId)
                .eq(FileDO.STATE, FileState.PENDING)
                .gt(FileDO.EXPIRE_AT, nowSeconds));
    }

    @Override
    public long sumPublishedBytes(Long ownerUserId) {
        if (ownerUserId == null) {
            return 0;
        }
        return baseMapper.selectPublishedBytes(ownerUserId);
    }

    @Override
    public List<Long> findOwnedIds(Collection<Long> fileIds, Long ownerUserId) {
        // ownerUserId 为 null 时直接返回空：绝不能让"owner 为空"变成"人人是 owner"
        if (fileIds == null || fileIds.isEmpty() || ownerUserId == null) {
            return List.of();
        }
        return CollectionUtil.toList(list(new SmartQueryWrapper<FileDO>()
                        .select(FileDO.ID)
                        .in(FileDO.ID, fileIds)
                        .eq(FileDO.OWNER_USER_ID, ownerUserId)
                        .eq(FileDO.STATE, FileState.PUBLISHED)),
                FileDO::getId);
    }

    @Override
    public void delete(Long fileId) {
        removeById(fileId);
    }

    @Override
    public List<File> findExpiredPending(long expireBefore, int limit) {
        // 必须带 isNotNull：expire_at 为空的 PENDING 属于异常数据（正常一定有值），
        // 用 lt 比较时 NULL 不会命中，会变成永远清不掉的残留记录
        return CollectionUtil.toList(
                list(new SmartQueryWrapper<FileDO>()
                        .eq(FileDO.STATE, FileState.PENDING)
                        .isNotNull(FileDO.EXPIRE_AT)
                        .lt(FileDO.EXPIRE_AT, expireBefore)
                        .orderByAsc(FileDO.EXPIRE_AT)
                        .last("LIMIT " + Math.max(1, limit))),
                FileDOConverter.INSTANCE::toModel);
    }

    @Override
    public List<File> findDeletedBefore(long deleteBefore, int limit) {
        return CollectionUtil.toList(baseMapper.selectDeletedBefore(deleteBefore, Math.max(1, limit)),
                FileDOConverter.INSTANCE::toModel);
    }

    @Override
    public void removePhysically(Long fileId) {
        baseMapper.deletePhysically(fileId);
    }
}

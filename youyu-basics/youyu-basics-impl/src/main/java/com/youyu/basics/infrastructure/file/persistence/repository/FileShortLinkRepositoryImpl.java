package com.youyu.basics.infrastructure.file.persistence.repository;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.youyu.basics.domain.file.model.FileShortLink;
import com.youyu.basics.domain.file.repository.FileShortLinkRepository;
import com.youyu.basics.infrastructure.file.persistence.converter.FileShortLinkDOConverter;
import com.youyu.basics.infrastructure.file.persistence.entity.FileShortLinkDO;
import com.youyu.basics.infrastructure.file.persistence.mapper.FileShortLinkMapper;
import com.youyu.framework.datasource.mybatis.BaseRepositoryImpl;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import org.springframework.stereotype.Repository;

/**
 * 短链仓储实现。
 * <p>
 * 所有查询/更新都走 MyBatis-Plus：实体上的 {@code @TableLogic} 会自动追加
 * {@code delete_time = 0}，撤销后的短链天然查不到、更新不到。
 */
@Repository
public class FileShortLinkRepositoryImpl extends BaseRepositoryImpl<FileShortLinkDO, FileShortLinkMapper, Long>
        implements FileShortLinkRepository {

    @Override
    public boolean save(FileShortLink link) {
        // 短码冲突会抛 DuplicateKeyException，由应用层换码重试
        return baseDao.insert(FileShortLinkDOConverter.INSTANCE.toDO(link)) > 0;
    }

    @Override
    public FileShortLink findByCode(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        FileShortLinkDO linkDO = getFirst(new SmartQueryWrapper<FileShortLinkDO>()
                .eq(FileShortLinkDO.CODE, code));
        return FileShortLinkDOConverter.INSTANCE.toModel(linkDO);
    }

    @Override
    public boolean revoke(Long id) {
        // deleteById 会被 @TableLogic 转成 UPDATE delete_time = unix_timestamp()
        return baseDao.deleteById(id) > 0;
    }

    @Override
    public void touch(Long id) {
        update(new UpdateWrapper<FileShortLinkDO>()
                .eq(FileShortLinkDO.ID, id)
                // 用 SQL 自增而不是「读出来 +1 再写回」，避免并发丢计数
                .setSql(FileShortLinkDO.ACCESS_COUNT + " = " + FileShortLinkDO.ACCESS_COUNT + " + 1")
                .set(FileShortLinkDO.LAST_ACCESS_TIME, LocalDateTime.now()));
    }
}

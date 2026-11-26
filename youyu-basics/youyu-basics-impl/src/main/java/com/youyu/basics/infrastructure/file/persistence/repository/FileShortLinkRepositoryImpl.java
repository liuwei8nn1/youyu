package com.youyu.basics.infrastructure.file.persistence.repository;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.youyu.basics.domain.file.model.FileShortLink;
import com.youyu.basics.domain.file.repository.FileShortLinkRepository;
import com.youyu.basics.infrastructure.file.persistence.converter.FileShortLinkDOConverter;
import com.youyu.basics.infrastructure.file.persistence.entity.FileShortLinkDO;
import com.youyu.basics.infrastructure.file.persistence.mapper.FileShortLinkMapper;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import org.springframework.stereotype.Repository;

/**
 * 短链仓储实现。
 * <p>
 * 所有查询/更新都走 MyBatis-Plus：实体上的 {@code @TableLogic} 会自动追加
 * {@code delete_time IS NULL}，撤销后的短链天然查不到、更新不到。
 */
@Repository
public class FileShortLinkRepositoryImpl
        extends com.baomidou.mybatisplus.extension.service.impl.ServiceImpl<FileShortLinkMapper, FileShortLinkDO>
        implements FileShortLinkRepository {

    @Override
    public boolean save(FileShortLink link) {
        // 短码冲突会抛 DuplicateKeyException，由应用层换码重试
        return super.save(FileShortLinkDOConverter.INSTANCE.toDO(link));
    }

    @Override
    public FileShortLink findByCode(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        FileShortLinkDO linkDO = getOne(new SmartQueryWrapper<FileShortLinkDO>()
                .eq(FileShortLinkDO.CODE, code), false);
        return FileShortLinkDOConverter.INSTANCE.toModel(linkDO);
    }

    @Override
    public boolean revoke(Long id) {
        // removeById 会被 @TableLogic 转成 UPDATE delete_time = unix_timestamp()
        return removeById(id);
    }

    @Override
    public void touch(Long id) {
        update(null, new UpdateWrapper<FileShortLinkDO>()
                .eq(FileShortLinkDO.ID, id)
                // 用 SQL 自增而不是「读出来 +1 再写回」，避免并发丢计数
                .setSql(FileShortLinkDO.ACCESS_COUNT + " = " + FileShortLinkDO.ACCESS_COUNT + " + 1")
                .set(FileShortLinkDO.LAST_ACCESS_TIME, LocalDateTime.now()));
    }
}

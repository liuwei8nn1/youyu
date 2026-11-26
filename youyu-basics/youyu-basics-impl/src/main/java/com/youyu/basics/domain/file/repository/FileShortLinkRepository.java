package com.youyu.basics.domain.file.repository;

import com.youyu.basics.domain.file.model.FileShortLink;

/**
 * 文件短链仓储。
 */
public interface FileShortLinkRepository {

    /**
     * 保存短链。
     * <p>
     * 短码冲突时抛 {@code DuplicateKeyException}，由应用层换码重试。
     *
     * @return 是否成功
     */
    boolean save(FileShortLink link);

    /**
     * 按短码查询（已撤销的记录查不到）。
     */
    FileShortLink findByCode(String code);

    /**
     * 撤销（逻辑删除）。
     *
     * @return 是否实际更新（并发下已被撤销时返回 false）
     */
    boolean revoke(Long id);

    /**
     * 记录一次跳转：访问次数 +1，刷新最后访问时间。
     */
    void touch(Long id);
}

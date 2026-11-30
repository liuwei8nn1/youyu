package com.youyu.auth.domain.repository;

import java.util.List;

/**
 * 密码历史仓储
 * <p>
 * 只保存「已经被替换掉」的历史密文，用于「最近 N 次密码禁止复用」。
 * 当前密码不在历史表里（在 {@code yy_user_identity.password}），判定时要两者一起比。
 */
public interface PasswordHistoryRepository {

    /**
     * 追加一条历史密码
     *
     * @param identityId      用户身份ID
     * @param encodedPassword 已加密的密码
     */
    void save(Long identityId, String encodedPassword);

    /**
     * 查询最近 N 条历史密码（按时间倒序）
     *
     * @param identityId 用户身份ID
     * @param limit      最多返回条数
     */
    List<String> findRecent(Long identityId, int limit);

    /**
     * 只保留最近 N 条，超出的删除（避免历史表无限增长）
     */
    void deleteBeyond(Long identityId, int keep);
}

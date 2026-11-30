package com.youyu.auth.application.service;

import com.youyu.auth.domain.repository.PasswordHistoryRepository;
import com.youyu.common.util.PasswordUtil;
import com.youyu.common.validator.ValidateException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * 密码历史服务
 * <p>
 * 解决「改了密码又改回去」的问题：记下每一次被替换掉的密文，
 * 新密码只要命中当前密码或最近 {@code auth.password-history.size} 条历史就拒绝。
 * <p>
 * {@code size <= 0} 表示关闭该策略（只做「不能与当前密码相同」的基本校验）。
 */
@Slf4j
@Service
public class PasswordHistoryService {

    private final PasswordHistoryRepository passwordHistoryRepository;

    /** 保留并比对的最近密码条数，默认 5；设为 0 关闭复用校验 */
    private final int historySize;

    public PasswordHistoryService(PasswordHistoryRepository passwordHistoryRepository,
                                  @Value("${auth.password-history.size:5}") int historySize) {
        this.passwordHistoryRepository = passwordHistoryRepository;
        this.historySize = historySize;
    }

    /**
     * 校验新密码未被复用
     * <p>
     * 「当前密码」单独拿出来比：它还没进历史表，只判历史会漏掉「连续两次设成同一个密码」。
     *
     * @param identityId      用户身份ID
     * @param currentEncoded  当前密码密文
     * @param newRawPassword  新密码明文
     * @throws ValidateException 命中当前密码或历史密码
     */
    public void assertNotReused(Long identityId, String currentEncoded, String newRawPassword) {
        if (PasswordUtil.matches(newRawPassword, currentEncoded)) {
            throw new ValidateException("新密码不能与当前密码相同");
        }
        if (historySize <= 0) {
            return;
        }
        for (String history : passwordHistoryRepository.findRecent(identityId, historySize)) {
            if (PasswordUtil.matches(newRawPassword, history)) {
                throw new ValidateException("新密码不能与最近 " + historySize + " 次使用过的密码相同");
            }
        }
    }

    /**
     * 记录一个「被替换掉的旧密码」并裁剪历史
     * <p>
     * 必须在写库前调用：此时 {@code oldEncodedPassword} 还是当前密码。
     *
     * @param identityId       用户身份ID
     * @param oldEncodedPassword 即将失效的密码密文
     */
    public void recordReplaced(Long identityId, String oldEncodedPassword) {
        if (historySize <= 0 || oldEncodedPassword == null || oldEncodedPassword.isEmpty()) {
            return;
        }
        passwordHistoryRepository.save(identityId, oldEncodedPassword);
        passwordHistoryRepository.deleteBeyond(identityId, historySize);
        log.debug("记录历史密码，identityId: {}, keep: {}", identityId, historySize);
    }
}

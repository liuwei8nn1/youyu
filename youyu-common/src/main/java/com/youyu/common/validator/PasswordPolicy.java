package com.youyu.common.validator;

import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.exception.ClientFaultException;
import com.youyu.common.i18n.AssertParam;

/**
 * 统一密码强度策略
 * <p>
 * 规则：8-64 位，不含空白字符，且至少包含「大写字母 / 小写字母 / 数字 / 符号」中的两类。
 * 所有设置新密码的入口（注册、修改密码、管理员重置、创建员工）都必须走这里，
 * 避免各服务各写一套长度判断。
 */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 8;

    public static final int MAX_LENGTH = 64;

    private PasswordPolicy() {
    }

    /**
     * 校验密码强度，不合规直接抛 {@link com.youyu.common.exception.ClientFaultException}。
     *
     * @param password 明文密码
     */
    public static void validate(String password) {
        AssertParam.assertTrue(password != null && !password.isBlank(), BaseI18nKey.USER_PASSWORD_REQUIRED);
        AssertParam.assertTrue(password.length() >= MIN_LENGTH && password.length() <= MAX_LENGTH, BaseI18nKey.PASSWORD_LENGTH_INVALID,  MIN_LENGTH,  MAX_LENGTH);
        if (password.chars().anyMatch(Character::isWhitespace)) {
            throw ClientFaultException.of(BaseI18nKey.PASSWORD_WHITESPACE_FORBIDDEN);
        }

        int kinds = 0;
        if (password.chars().anyMatch(Character::isUpperCase)) {
            kinds++;
        }
        if (password.chars().anyMatch(Character::isLowerCase)) {
            kinds++;
        }
        if (password.chars().anyMatch(Character::isDigit)) {
            kinds++;
        }
        if (password.chars().anyMatch(c -> !Character.isLetterOrDigit(c))) {
            kinds++;
        }
        if (kinds < 2) {
            throw ClientFaultException.of(BaseI18nKey.PASSWORD_COMPLEXITY_INSUFFICIENT);
        }
    }
}

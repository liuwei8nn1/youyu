package com.youyu.common.validator;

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
     * 校验密码强度，不合规直接抛 {@link ValidateException}。
     *
     * @param password 明文密码
     */
    public static void validate(String password) {
        if (password == null || password.isBlank()) {
            throw new ValidateException("密码不能为空");
        }
        if (password.length() < MIN_LENGTH || password.length() > MAX_LENGTH) {
            throw new ValidateException("密码长度必须在" + MIN_LENGTH + "-" + MAX_LENGTH + "位之间");
        }
        if (password.chars().anyMatch(Character::isWhitespace)) {
            throw new ValidateException("密码不能包含空白字符");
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
            throw new ValidateException("密码必须包含大写字母、小写字母、数字、符号中的至少两类");
        }
    }
}

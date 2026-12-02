package com.youyu.user.domain.query;

/**
 * 用户查询条件（领域查询对象）
 * <p>
 * 读侧参数对象，与 {@code domain/command} 的写侧指令对称。
 *
 * @author LiuWei
 * @since 2026/9/2
 */
public record UserQuery(String username, String phone) {
}

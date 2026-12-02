package com.youyu.user.domain.command;

import java.time.LocalDate;

import lombok.Builder;

/**
 * 更新用户资料参数。
 */
@Builder(toBuilder = true)
public record UpdateProfileCmd(String nickname,
                               String avatar,
                               String email,
                               String phone,
                               Integer gender,
                               LocalDate birthday,
                               String signature) {
}

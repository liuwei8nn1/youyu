package com.youyu.user.interfaces.vo;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
public class UserProfileVO {
    private String id;
    private String identityId;
    private String username;
    private String nickname;
    private String avatar;
    private String email;
    private String phone;
    private Integer gender;
    private LocalDate birthday;
    private String signature;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
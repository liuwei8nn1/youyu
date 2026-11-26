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
    /**
     * 头像访问地址（带有效期令牌，可直接用于 {@code <img src>}）。
     * <p>
     * 落库存的是 fileId，这里是返回前实时换出来的地址；
     * 前端若要重新提交头像，应回传 {@link #avatarFileId} 而不是本字段
     * （本字段是带过期时间的 URL，写回库会在一小时后失效）。
     */
    private String avatar;
    /** 头像对应的文件ID（提交时用这个） */
    private String avatarFileId;
    private String email;
    private String phone;
    private Integer gender;
    private LocalDate birthday;
    private String signature;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
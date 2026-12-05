package com.youyu.user.interfaces.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
public class UserProfileVO {
    @Schema(description = "用户ID")
    private String id;
    @Schema(description = "登录身份ID")
    private String identityId;
    @Schema(description = "登录用户名")
    private String username;
    @Schema(description = "昵称")
    private String nickname;
    /**
     * 头像访问地址（带有效期令牌，可直接用于 {@code <img src>}）。
     * <p>
     * 落库存的是 fileId，这里是返回前实时换出来的地址；
     * 前端若要重新提交头像，应回传 {@link #avatarFileId} 而不是本字段
     * （本字段是带过期时间的 URL，写回库会在一小时后失效）。
     */
    @Schema(description = "头像")
    private String avatar;
    /** 头像对应的文件ID（提交时用这个） */
    @Schema(description = "头像对应的文件ID（提交时用这个）")
    private String avatarFileId;
    @Schema(description = "邮箱")
    private String email;
    @Schema(description = "手机号")
    private String phone;
    @Schema(description = "性别（0-未知 1-男 2-女）")
    private Integer gender;
    @Schema(description = "生日")
    private LocalDate birthday;
    @Schema(description = "个性签名")
    private String signature;
    @Schema(description = "创建时间")
    private LocalDateTime createTime;
    @Schema(description = "更新时间")
    private LocalDateTime updateTime;
}
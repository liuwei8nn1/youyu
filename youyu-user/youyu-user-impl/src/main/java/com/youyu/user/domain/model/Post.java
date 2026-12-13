package com.youyu.user.domain.model;

import com.youyu.common.i18n.I18N;
import com.youyu.framework.datasource.mybatis.BaseDO;
import com.youyu.user.api.constant.UserI18nKey;
import lombok.Getter;
import lombok.Setter;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 岗位领域模型
 * <p>
 * 平台岗位与商户岗位统一存放于本表，用 {@link #merchantId} 区分：
 * <ul>
 *   <li>{@code merchantId == 0} 平台岗位</li>
 *   <li>{@code merchantId} 为正整数时是商户自有岗位</li>
 * </ul>
 * {@code postCode} 在同一 {@code merchantId} 内唯一。
 */
@Getter
@Setter
public class Post extends BaseDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 所属商户ID（0 = 平台岗位） */
    private Long merchantId;

    /** 岗位编码 */
    private String postCode;

    /** 岗位名称 */
    private String postName;

    /** 排序号 */
    private Integer sortOrder;

    /** 状态: 0-禁用, 1-启用 */
    private Integer status;

    /** 备注 */
    private String remark;

    /**
     * 创建岗位
     */
    public static Post create(Long merchantId, String postCode, String postName, Integer sortOrder, String remark) {
        if (postCode == null || postCode.trim().isEmpty()) {
            throw new IllegalArgumentException(I18N.msg(UserI18nKey.POST_CODE_REQUIRED));
        }
        if (postName == null || postName.trim().isEmpty()) {
            throw new IllegalArgumentException(I18N.msg(UserI18nKey.POST_NAME_REQUIRED));
        }

        Post post = new Post();
        post.merchantId = merchantId;
        post.postCode = postCode.trim().toUpperCase();
        post.postName = postName;
        post.sortOrder = sortOrder != null ? sortOrder : 0;
        post.status = 1;
        post.remark = remark;
        post.initTime(LocalDateTime.now());
        return post;
    }

    /**
     * 更新岗位信息（编码与归属不允许修改）
     */
    public void updateInfo(String postName, Integer sortOrder, Integer status, String remark) {
        if (postName != null && !postName.trim().isEmpty()) {
            this.postName = postName;
        }
        if (sortOrder != null) {
            this.sortOrder = sortOrder;
        }
        if (status != null) {
            this.status = status;
        }
        this.remark = remark;
    }

    /**
     * 是否平台岗位
     */
    public boolean isPlatformPost() {
        return merchantId != null && merchantId == 0L;
    }
}

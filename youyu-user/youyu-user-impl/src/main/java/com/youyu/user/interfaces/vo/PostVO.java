package com.youyu.user.interfaces.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 岗位VO
 */
@Data
public class PostVO {
    private Long id;

    /** 所属商户ID（null = 平台岗位） */
    private Long merchantId;

    private String postCode;
    private String postName;
    private Integer sortOrder;
    private Integer status;
    private String remark;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}

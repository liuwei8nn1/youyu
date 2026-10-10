package com.youyu.basics.interfaces.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 字典视图对象
 * <p>
 * 面向前端展示，Long 类型 ID 转为 String 避免 JavaScript 精度丢失。
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Data
public class DictVO {

    private String id;
    private String dictType;
    private String dictKey;
    private String dictValue;
    private String dictLabel;
    private Integer sortOrder;
    private String remark;
    private Integer status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
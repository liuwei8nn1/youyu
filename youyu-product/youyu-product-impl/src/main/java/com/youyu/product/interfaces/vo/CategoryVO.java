package com.youyu.product.interfaces.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 商品分类视图对象
 * <p>
 * 面向前端展示，Long 类型 ID 转为 String 避免 JavaScript 精度丢失。
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Data
public class CategoryVO {

    private String id;
    private String parentId;
    private String categoryName;
    private Integer level;
    private Integer sortOrder;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    private List<CategoryVO> children;
}
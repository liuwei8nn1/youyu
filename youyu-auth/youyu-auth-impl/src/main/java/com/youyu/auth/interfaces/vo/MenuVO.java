package com.youyu.auth.interfaces.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
public class MenuVO {
    private Long id;
    private Long parentId;
    private String name;
    private String path;
    private String component;
    private String icon;
    private String permissionCode;
    private Integer type;
    private Integer targetUserType;
    /** 归属作用域: 1-仅平台, 2-平台与商户（只有两态，无「通用」） */
    private Integer scope;
    private Integer visible;
    private Integer status;
    private Integer sortOrder;
    private String redirect;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    private List<MenuVO> children;
}

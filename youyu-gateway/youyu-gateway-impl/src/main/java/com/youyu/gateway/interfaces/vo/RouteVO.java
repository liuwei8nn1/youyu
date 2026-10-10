package com.youyu.gateway.interfaces.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 路由配置视图对象
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RouteVO {

    private String id;
    private String routeId;
    private String uri;
    private String predicates;
    private String filters;
    private Integer order;
    private Integer status;
}
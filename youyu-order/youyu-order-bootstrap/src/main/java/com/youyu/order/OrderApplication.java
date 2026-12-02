package com.youyu.order;

import com.youyu.auth.api.client.AuthFeignClient;
import com.youyu.basics.api.operlog.OperLogFeignClient;
import com.youyu.framework.BaseApplication;
import com.youyu.product.api.client.ProductFeignClient;
import com.youyu.user.api.client.UserFeignClient;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;

/**
 * 订单服务启动类
 * <p>
 * 注意:
 * - 使用 clients 属性显式指定需要的 Feign Client,避免扫描不必要的接口
 * - 如果需要添加新的 Feign Client,在这里显式声明
 * - {@code AuthFeignClient} 必须声明：它决定 {@code @Permission} 切面是否装配，
 *   不声明则本服务的权限注解全部失效
 */
@SpringBootApplication
@EnableDiscoveryClient
@MapperScan("com.youyu.order.infrastructure.persistence.mapper")
@EnableFeignClients(clients = {
    UserFeignClient.class,      // 用户服务 Feign Client
    ProductFeignClient.class,   // 商品服务 Feign Client
    AuthFeignClient.class,      // 权限判定回源（缺失则 @Permission 切面不装配）
    OperLogFeignClient.class    // 操作日志写入（MQ 补偿重放审计）
})
public class OrderApplication extends BaseApplication {
    public static void main(String[] args) {
        startup(OrderApplication.class, args);
    }
}

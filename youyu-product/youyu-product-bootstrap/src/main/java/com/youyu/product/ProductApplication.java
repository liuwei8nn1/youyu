package com.youyu.product;

import com.youyu.framework.BaseApplication;
import com.youyu.auth.api.client.AuthFeignClient;
import com.youyu.basics.api.operlog.OperLogFeignClient;
import com.youyu.order.api.client.OrderFeignClient;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;

@SpringBootApplication
@EnableDiscoveryClient
// OrderFeignClient：删除商品前校验未完成订单数（跨服务只读查询）
@EnableFeignClients(clients = { AuthFeignClient.class, OperLogFeignClient.class, OrderFeignClient.class })
@MapperScan("com.youyu.product.infrastructure.persistence.mapper")
public class ProductApplication extends BaseApplication {
    public static void main(String[] args) {
        startup(ProductApplication.class, args);
    }
}

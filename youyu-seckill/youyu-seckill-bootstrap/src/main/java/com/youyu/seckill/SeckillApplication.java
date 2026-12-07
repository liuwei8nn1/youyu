package com.youyu.seckill;

import com.youyu.auth.api.client.AuthFeignClient;
import com.youyu.basics.api.operlog.OperLogFeignClient;
import com.youyu.framework.BaseApplication;
import com.youyu.product.api.client.ProductFeignClient;
import com.youyu.user.api.client.UserFeignClient;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;

/**
 * 秒杀服务启动类
 * <p>
 * {@code AuthFeignClient} 用于权限判定回源：它的存在与否决定
 * {@code @Permission} 切面是否装配（见 {@code AuthServiceSdkAutoConfiguration}）。
 * {@code ProductFeignClient} 用于活动创建/更新时回源商品（继承商户归属）。
 * {@code UserFeignClient} 用于抢购前校验所选地址并固定快照。
 */
@SpringBootApplication
@EnableDiscoveryClient
@EnableFeignClients(clients = { AuthFeignClient.class, OperLogFeignClient.class, ProductFeignClient.class, UserFeignClient.class })
public class SeckillApplication extends BaseApplication {
    public static void main(String[] args) {
        startup(SeckillApplication.class, args);
    }
}

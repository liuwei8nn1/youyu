package com.youyu.basics;

import com.youyu.auth.api.client.AuthFeignClient;
import com.youyu.framework.BaseApplication;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;

/**
 * 用户服务启动类
 * <p>
 * {@code AuthFeignClient} 用于权限判定回源：它的存在与否决定
 * {@code @Permission} 切面是否装配（见 {@code AuthServiceSdkAutoConfiguration}）。
 */
@SpringBootApplication
@EnableDiscoveryClient
@MapperScan("com.youyu.basics.infrastructure.*.*.mapper")
@EnableFeignClients(clients = AuthFeignClient.class)
public class BasicsApplication extends BaseApplication {

    public static void main(String[] args) {
        startup(BasicsApplication.class, args);
    }
}

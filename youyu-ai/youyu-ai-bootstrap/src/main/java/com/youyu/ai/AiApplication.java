package com.youyu.ai;

import com.youyu.auth.api.client.AuthFeignClient;
import com.youyu.framework.BaseApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;

/**
 * AI 服务启动类
 * <p>
 * {@code AuthFeignClient} 用于权限判定回源：它的存在与否决定
 * {@code @Permission} 切面是否装配（见 {@code AuthServiceSdkAutoConfiguration}）。
 *
 * @author YouYu Team
 * @since 2026/05/07
 */
@SpringBootApplication
@EnableDiscoveryClient
@EnableFeignClients(clients = AuthFeignClient.class)
public class AiApplication extends BaseApplication {

    public static void main(String[] args) {
        startup(AiApplication.class, args);
        System.out.println("========================================");
        System.out.println("   YouYu AI Service Started Successfully!");
        System.out.println("========================================");
    }
}

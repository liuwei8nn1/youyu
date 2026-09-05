package com.youyu.basics;

import com.youyu.framework.BaseApplication;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

/**
 * 用户服务启动类
 */
@SpringBootApplication
@EnableDiscoveryClient
@MapperScan("com.youyu.basics.infrastructure.*.mapper")
public class BasicsApplication extends BaseApplication {

    public static void main(String[] args) {
        startup(BasicsApplication.class, args);
    }
}

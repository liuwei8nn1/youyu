package com.youyu.user;

import com.youyu.auth.api.client.AuthAccountFeignClient;
import com.youyu.auth.api.client.AuthFeignClient;
import com.youyu.auth.api.client.AuthRoleFeignClient;
import com.youyu.auth.api.client.AuthUserRoleFeignClient;
import com.youyu.auth.api.client.UserIdentityFeignClient;
import com.youyu.basics.api.file.DownloadRecordFeignClient;
import com.youyu.basics.api.file.FileFeignClient;
import com.youyu.basics.api.operlog.OperLogFeignClient;
import com.youyu.framework.BaseApplication;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;

/**
 * 用户服务启动类
 */
@SpringBootApplication
@EnableDiscoveryClient
@MapperScan("com.youyu.user.infrastructure.persistence.mapper")
@EnableFeignClients(clients = { UserIdentityFeignClient.class, AuthFeignClient.class,
        AuthAccountFeignClient.class, AuthUserRoleFeignClient.class, AuthRoleFeignClient.class,
        FileFeignClient.class, DownloadRecordFeignClient.class, OperLogFeignClient.class })
public class UserApplication extends BaseApplication {

    public static void main(String[] args) {
        startup(UserApplication.class, args);
    }
}

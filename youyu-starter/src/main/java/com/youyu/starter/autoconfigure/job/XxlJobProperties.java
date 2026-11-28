package com.youyu.starter.autoconfigure.job;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * xxl-job 配置
 * <pre>{@code
 * xxl:
 *   job:
 *     enabled: true                      # 是否启用，默认关闭，不影响本地启动
 *     access-token: ''                   # 调度中心访问令牌
 *     admin:
 *       addresses: http://127.0.0.1:8080/xxl-job-admin
 *     executor:
 *       appname: youyu-user              # 执行器名称，需与调度中心登记一致
 *       address: ''
 *       ip: ''
 *       port: 9999
 *       logpath: /data/applogs/xxl-job/jobhandler
 *       logretentiondays: 30
 * }</pre>
 */
@Data
@ConfigurationProperties(prefix = "xxl.job")
public class XxlJobProperties {

    /** 是否启用 xxl-job，默认关闭（本地不启动 xxl-job 不影响应用启动） */
    private boolean enabled = false;

    /** 调度中心访问令牌，为空则不校验 */
    private String accessToken;

    private Admin admin = new Admin();

    private Executor executor = new Executor();

    @Data
    public static class Admin {

        /** 调度中心部署地址，多个用逗号分隔 */
        private String addresses;
    }

    @Data
    public static class Executor {

        /** 执行器 AppName，需与调度中心登记一致 */
        private String appname;

        /** 执行器注册地址，为空则自动注册 */
        private String address;

        /** 执行器 IP，为空则自动获取 */
        private String ip;

        /** 执行器端口 */
        private int port = 9999;

        /** 执行器日志路径 */
        private String logpath = "/data/applogs/xxl-job/jobhandler";

        /** 执行器日志保留天数 */
        private int logretentiondays = 30;
    }
}

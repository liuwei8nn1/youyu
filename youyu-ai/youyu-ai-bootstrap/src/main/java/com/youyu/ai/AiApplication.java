package com.youyu.ai;

import com.youyu.auth.api.client.AuthFeignClient;
import com.youyu.basics.api.file.FileFeignClient;
import com.youyu.basics.api.meta.MetaFeignClient;
import com.youyu.basics.api.operlog.OperLogFeignClient;
import com.youyu.framework.BaseApplication;
import com.youyu.order.api.client.OrderFeignClient;
import com.youyu.product.api.client.ProductFeignClient;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * AI 服务启动类
 * <p>
 * {@code AuthFeignClient} 用于权限判定回源：它的存在与否决定
 * {@code @Permission} 切面是否装配（见 {@code AuthServiceSdkAutoConfiguration}）。
 * <p>
 * {@code OrderFeignClient} 用于会话中拉取登录用户本人的最近订单摘要（只读）。
 * <p>
 * {@code ProductFeignClient} 用于商品事实只读工具按消息商品 ID 查询商品基本信息（只读）。
 * <p>
 * {@code @EnableFeignClients} 是显式列表，新增 Feign 客户端必须登记在这里，否则启动时不会生成代理 Bean。
 * <p>
 * {@code FileFeignClient} 用于知识库登记时校验文件归属，以及异步处理时读取文件元信息与字节内容（只读）。
 * {@code MetaFeignClient} 用于读取平台默认层的知识库检索调优配置（yy_meta，本地缓存 + 广播失效）。
 * <p>
 * {@code @EnableScheduling} 供 {@code interfaces/task} 下的触发入口使用
 * （日用量聚合）；生产换 xxl-job 时把它停掉即可，任务实现不受影响。
 */
@SpringBootApplication
@EnableDiscoveryClient
@EnableFeignClients(clients = { AuthFeignClient.class, OperLogFeignClient.class, OrderFeignClient.class,
        ProductFeignClient.class, FileFeignClient.class, MetaFeignClient.class })
@EnableScheduling
public class AiApplication extends BaseApplication {

    public static void main(String[] args) {
        startup(AiApplication.class, args);
        System.out.println("========================================");
        System.out.println("   Youyu AI Service Started Successfully!");
        System.out.println("========================================");
    }
}

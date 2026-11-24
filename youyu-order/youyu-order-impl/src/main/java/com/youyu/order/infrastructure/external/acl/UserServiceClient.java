package com.youyu.order.infrastructure.external.acl;

import com.alibaba.fastjson2.JSON;
import com.youyu.user.api.dto.AddressDTO;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

/**
 * 用户服务 HTTP 客户端（防腐层 - ACL）
 * <p>
 * 职责:
 * 1. 封装对外部微服务的 HTTP 调用
 * 2. 处理协议转换(JSON → Java Object)
 * 3. 隔离外部系统的变化
 * 4. 统一异常处理
 * <p>
 * 使用场景:
 * - 当对方服务是 Go/Python 等其他语言,没有提供 Java SDK 时
 * - 当对方服务没有提供 Feign Client 时
 * - 需要适配不同的 API 风格(REST/gRPC/GraphQL)
 * <p>
 * DDD 设计说明:
 * - 这是 Anti-Corruption Layer (ACL,防腐层)
 * - 防止外部系统的"腐败"影响到领域层
 * - 将外部 API 转换为内部熟悉的接口
 * <p>
 * <b>与 {@code UserRepositoryImpl} 的关系</b>：后者走 {@code UserFeignClient}
 * （服务发现 / 直连 + 熔断降级），是当前生产路径；本类是「不用 Feign、
 * 纯 HTTP 直连」的示范实现，用于说明 ACL 该怎么写。
 * <p>
 * <b>路径约定</b>：目标端点为 user 服务的内部接口
 * {@code GET /internal/user/defaultAddress?userId=}，
 * 标识符走 query 参数而非路径变量，见 {@code docs/规范/开发规范.md}「接口路径规范」。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class UserServiceClient {

    private final RestTemplate restTemplate;

    /**
     * 用户服务的基础 URL。
     * <p>
     * 优先读 {@code service.url.user-service}（与 Feign 客户端同一份配置，
     * 本地直连时为 {@code http://localhost:9005}）；
     * 未配置时回落到 K8s 内的服务名 {@code user-service}。
     */
    @Value("${service.url.user-service:http://user-service:8080}")
    private String baseUrl;

    /**
     * 外部服务返回的地址响应结构。
     * <p>
     * 注意:
     * - 这个类只用于接收外部服务的响应
     * - 不应该暴露给领域层
     * - 应该在 Adapter 层转换为领域对象
     */
    @Data
    public static class AddressResponse {
        private Long addressId;
        private String receiverName;
        private String receiverPhone;
        private String province;
        private String city;
        private String district;
        private String detailAddress;
        private String zipCode;
        private Boolean isDefault;
    }

    /**
     * user 服务的统一响应包装（{@code Result}），此处只取关心的字段。
     */
    @Data
    public static class AddressResult {
        private String code;
        private String message;
        private AddressDTO data;
    }

    /**
     * 查询用户默认地址
     * <p>
     * 调用外部服务的 API: {@code GET /internal/user/defaultAddress?userId=}
     * <p>
     * 示例说明:
     * - 当对方服务提供 HTTP REST API 但没有 Java SDK 时使用
     * - 使用 RestTemplate 进行 HTTP 调用
     * - 处理 JSON 序列化和反序列化
     * - 统一异常处理和日志记录
     *
     * @param userId 用户ID
     * @return 地址响应,如果失败返回 null
     */
    public AddressResponse getDefaultAddress(Long userId) {
        String url = baseUrl + "/internal/user/defaultAddress?userId=" + userId;

        log.info("调用用户服务查询默认地址，userId: {}, url: {}", userId, url);

        try {
            // 1. 发起 HTTP GET 请求
            ResponseEntity<String> response = restTemplate.getForEntity(url, String.class);

            // 2. 检查 HTTP 响应状态码
            if (!response.getStatusCode().is2xxSuccessful()) {
                log.warn("调用用户服务失败，status: {}, userId: {}",
                    response.getStatusCode(), userId);
                return null;
            }

            // 3. 获取响应体
            String body = response.getBody();
            if (body == null || body.isEmpty()) {
                log.warn("用户服务返回空响应，userId: {}", userId);
                return null;
            }

            // 4. 解析 JSON 响应为 Java 对象（外层是 Result 包装，data 才是地址）
            AddressResult result = JSON.parseObject(body, AddressResult.class);
            if (result == null || result.getData() == null) {
                log.warn("用户服务未返回默认地址，userId: {}, code: {}, message: {}",
                    userId, result == null ? null : result.getCode(),
                    result == null ? null : result.getMessage());
                return null;
            }

            AddressDTO dto = result.getData();
            AddressResponse addressResponse = new AddressResponse();
            addressResponse.setAddressId(dto.getAddressId());
            addressResponse.setReceiverName(dto.getReceiverName());
            addressResponse.setReceiverPhone(dto.getReceiverPhone());
            addressResponse.setProvince(dto.getProvince());
            addressResponse.setCity(dto.getCity());
            addressResponse.setDistrict(dto.getDistrict());
            addressResponse.setDetailAddress(dto.getDetailAddress());
            addressResponse.setZipCode(dto.getZipCode());
            addressResponse.setIsDefault(dto.getIsDefault());

            log.info("调用用户服务成功，userId: {}, receiverName: {}",
                userId, addressResponse.getReceiverName());

            return addressResponse;

        } catch (Exception e) {
            log.error("调用用户服务异常，userId: {}", userId, e);
            return null;
        }
    }
}

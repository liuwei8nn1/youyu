package com.youyu.framework.security.encrypt;

import com.youyu.common.constant.ApiHeaderConstants;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 响应数据加密注解
 * <p>
 * 标注在 Controller 方法或类上，框架在响应序列化前对 {@code Result.data} 做 AES 加密，
 * 前端 H5 用同一把密钥解密。只加密 {@code data} 字段，{@code code}/{@code message}/{@code rootTraceId}
 * 保持明文，便于调试、网关日志与监控。
 * <p>
 * 使用示例：
 * <pre>{@code
 * @EncryptResponse
 * @GetMapping("/phone")
 * public Result<UserPhoneDTO> getPhone() { ... }
 * }</pre>
 * <p>
 * 密钥来源见 {@code ResponseEncryptProperties}，与网关签名 appSecret 共用一把密钥，
 * 派生时加盐（{@code "resp"}）与签名 HMAC 隔离，避免同一密钥复用带来的已知明文攻击面。
 * <p>
 * 注意：本加密是应用层二次加密，防的是"传输过程窃听"（日志系统、监控、CDN、代理能看到明文响应），
 * 不防"拿到前端产物的人"（H5 密钥对 AI 透明）；真正传输安全仍依赖 HTTPS。
 */
@Documented
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface EncryptResponse {

	/** 加密响应标记头：后端加密 data 后设置，前端据此识别密文响应并解密 */
	String HEADER_NAME = ApiHeaderConstants.ENCRYPTED;

	/** 请求触发头：非全局模式下，前端可带 {@code YY-Encrypt: 1} 临时触发本次响应加密（调试/灰度用） */
	String REQUEST_HEADER_NAME = ApiHeaderConstants.ENCRYPT;
}

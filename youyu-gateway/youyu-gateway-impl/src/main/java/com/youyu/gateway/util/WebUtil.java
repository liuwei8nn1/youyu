package com.youyu.gateway.util;

import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.model.Result;
import com.youyu.common.util.ClientIpResolver;
import com.youyu.common.util.JsonUtil;
import com.youyu.common.i18n.I18N;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import reactor.core.publisher.Mono;

import java.net.InetSocketAddress;

/**
 *
 * @author LiuWei
 * @since 2026/4/25
 */
public abstract class WebUtil {

	public static Mono<Void> writeTooManyRequests(ServerHttpResponse response, Object ext){
		response.setStatusCode(HttpStatus.OK);
		response.getHeaders().setContentType(MediaType.APPLICATION_JSON);

		Result<Object> error = Result.error(Result.TOO_MANY_REQUESTS, I18N.msg(BaseI18nKey.SENTINEL_FLOW_CONTROL)).setExt(ext);
		String body = JsonUtil.toJson(error);

		DataBuffer buffer = response.bufferFactory().wrap(body.getBytes());
		return response.writeWith(Mono.just(buffer));
	}

	/**
	 * 解析客户端真实 IP。
	 * <p>
	 * 部署链路 SLB → Ingress → 网关时，TCP 对端是 Ingress 的 IP，不是用户 IP；
	 * 头写入的正确性由链路上第一个可信写头代理（Ingress realip / SLB）保证。
	 * 解析顺序：X-Real-IP → X-Forwarded-For 第一个 → TCP 对端 → unknown，
	 * 见 {@link ClientIpResolver#resolve}。
	 * <p>
	 * 前提：网关端口只对集群内可达（Ingress 是唯一入口），请求头不可能被客户端直连伪造。
	 */
	public static String resolveClientIp(ServerHttpRequest request) {
		InetSocketAddress remoteAddress = request.getRemoteAddress();
		return ClientIpResolver.resolve(
				request.getHeaders().getFirst("X-Real-IP"),
				request.getHeaders().getFirst("X-Forwarded-For"),
				remoteAddress != null && remoteAddress.getAddress() != null
						? remoteAddress.getAddress().getHostAddress() : null);
	}



}
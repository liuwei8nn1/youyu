package com.youyu.gateway.filter;

import com.youyu.auth.api.model.PermissionLevel;
import com.youyu.common.util.StringUtil;
import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.i18n.I18N;
import com.youyu.common.context.UserInfo;
import com.youyu.common.context.UserType;
import com.youyu.common.model.Result;
import tools.jackson.core.JacksonException;
import com.youyu.common.util.JacksonJsonUtil;
import tools.jackson.databind.json.JsonMapper;
import lombok.Data;
import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.factory.AbstractGatewayFilterFactory;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.youyu.common.context.UserInfo.JWT_USERINFO;

/**
 * 权限检查过滤器（路由过滤器）
 * <p>
 * 执行顺序：在 GlobalFilter 之后执行，在 yml 中配置
 * <p>
 * 职责：
 * 1. 从 exchange attributes 中获取 UserInfo（由 JwtAndTraceIdFilter 设置）
 * 2. 检查用户类型是否满足权限要求（requiredUserType）
 * 3. 权限不足则返回 401（未登录）或 403（权限不足）
 * <p>
 * 配置示例：
 * <pre>
 * filters:
 *   - name: PermissionFilter
 *     args:
 *       requiredUserType: LOGIN           # 只需登录（顾客或员工）
 *       # requiredUserType: STAFF         # 员工（平台员工 + 商户员工）
 *       # requiredUserType: CUSTOMER      # 仅外部顾客
 *       # requiredUserType: CUSTOMER,STAFF  # 顾客或员工
 * </pre>
 * <p>
 * <b>可选值就是 {@link PermissionLevel} 枚举名，不多不少</b>：
 * {@code NONE} / {@code LOGIN} / {@code CUSTOMER} / {@code STAFF} / {@code MERCHANT}。
 * 大小写不敏感，支持逗号分隔多值。
 * <p>
 * 注意：
 * - 如果不配置 requiredUserType 或配置为空，表示无需权限，直接放行
 * - <b>拼错会阻止网关启动</b>：无法识别的值直接抛 {@link IllegalArgumentException}，
 *   而不是在启动期静默降级为「不鉴权」——那样等于整条路由裸奔。
 *   改完路由配置后务必重启网关确认。
 * - 如果配置了权限要求但 userInfo 为 null（未登录），返回 401
 * - 如果已登录但用户类型不满足要求，返回 403
 * - {@code MERCHANT} 与 {@code STAFF} 的用户类型集合都是 {@code Set.of(STAFF)}，
 *   但**并不等价**：{@code MERCHANT} 额外要求 {@code merchantId} 是正整数
 *   （见 {@code PermissionLevel#isAllowed(UserInfo)}），因此网关层能区分
 *   平台员工（merchantId 为 0）与商户员工。merchantId 来自 JWT claims，
 *   由 {@code JwtFilter} 透传进 {@code UserInfo}。
 */
@Component
public class PermissionFilter extends AbstractGatewayFilterFactory<PermissionFilter.Config> {

	private final JsonMapper objectMapper = JacksonJsonUtil.applyDefaults(JsonMapper.builder()).build();

	public PermissionFilter() {
		super(Config.class);
	}

	@Override
	public GatewayFilter apply(Config config) {
		// 预解析权限配置并缓存（Config 是单例，只需解析一次）
		Set<PermissionLevel> requiredLevels = config.getRequiredLevels();

		return (exchange, chain) -> {
			// 如果无需权限，直接放行
			if (requiredLevels.isEmpty() || requiredLevels.contains(PermissionLevel.NONE)) {
				return chain.filter(exchange);
			}

			// 从 attributes 中获取用户信息（由 JwtAndTraceIdFilter 设置）
			Object userInfoObj = exchange.getAttributes().get(JWT_USERINFO);
			
			if (!(userInfoObj instanceof UserInfo userInfo) || userInfo.isEmpty()) {
				// 未登录有两种形态：属性根本没放（null），或 JwtFilter 为「无 Token」显式放了
				// UserInfo.EMPTY。后者若继续往下走，hasPermission 必然 false，用户拿到的是
				// 「403 权限不足」——前端按 403 不跳登录，表现为「登录了但没权限」，所以这里统一 401。
				return writeUnauthorizedResponse(exchange, BaseI18nKey.AUTH_TOKEN_REQUIRED);
			}

			// 「必须先改密」只对员工硬拦截：初始密码由管理员设定（等同已泄露），
			// 改密前不能放开任何业务接口。顾客密码由本人设置，硬拦会连商品浏览/下单一起
			// 403，C 端如需约束由具体业务做软提示，不在网关一刀切。
			// 判定依据是 Token 里的 claim，所以改密后需要重新登录换取新 Token（前端会引导）。
			boolean staffMustChangePassword = userInfo.mustChangePassword()
					&& UserType.STAFF.getValue().equals(userInfo.getUserType());
			if (staffMustChangePassword && !isPasswordChangeAllowed(exchange)) {
				return writeMustChangePasswordResponse(exchange);
			}

			// 检查用户权限（MERCHANT 级别需要 merchantId，故传整个 UserInfo）
			boolean hasPermission = PermissionLevel.hasPermission(requiredLevels, userInfo);
			
			if (!hasPermission) {
				// 权限不足
				return writeForbiddenResponse(exchange, BaseI18nKey.AUTH_PERMISSION_DENIED);
			}

			// 权限验证通过，继续执行
			return chain.filter(exchange);
		};
	}

	/**
	 * 写入未授权响应（401）
	 */
	private Mono<Void> writeUnauthorizedResponse(ServerWebExchange exchange, String messageCode) {
		return writeErrorResponse(exchange, HttpStatus.UNAUTHORIZED, Result.UNAUTHORIZED, messageCode);
	}

	/**
	 * 「必须先改密」的放行白名单（外部路径，剥离前缀之前）
	 * <p>
	 * 只放行「改密码 / 登出 / 刷新 Token / 查询自己的会话」这几件事：
	 * 它们是完成改密并退出所必需的，其余业务接口一律拦。
	 */
	private static final Set<String> PASSWORD_CHANGE_ALLOWED_PATHS = Set.of(
			"/api/auth/user/changePassword",
			"/api/auth/sso/logout",
			"/api/auth/sso/logout-all",
			"/api/auth/sso/refresh",
			"/api/auth/sso/sessions"
	);

	private boolean isPasswordChangeAllowed(ServerWebExchange exchange) {
		String path = exchange.getRequest().getPath().value();
		return PASSWORD_CHANGE_ALLOWED_PATHS.contains(path);
	}

	/**
	 * 写入「必须先修改密码」响应（HTTP 200 + 独立业务码）
	 * <p>
	 * 员工首次登录没改密是<b>预期状态</b>，不是接口错误：把它打成 403 会让每个新员工的
	 * 每次业务请求都进 4xx 错误率。前端按 body 的 403003 跳改密页即可。
	 */
	private Mono<Void> writeMustChangePasswordResponse(ServerWebExchange exchange) {
		return writeErrorResponse(exchange, HttpStatus.OK,
				Result.MUST_CHANGE_PASSWORD, BaseI18nKey.AUTH_PASSWORD_CHANGE_REQUIRED);
	}

	/**
	 * 写入禁止访问响应（403）
	 */
	private Mono<Void> writeForbiddenResponse(ServerWebExchange exchange, String messageCode) {
		// 权限不足统一用 403002：403001 已定义为「账号被禁 / 设备不在线」（JwtFilter 使用）
		return writeErrorResponse(exchange, HttpStatus.FORBIDDEN, Result.PERMISSION_DENIED, messageCode);
	}

	/**
	 * 写入错误响应
	 */
	private Mono<Void> writeErrorResponse(ServerWebExchange exchange, HttpStatus status, 
	                                      String code, String messageCode) {
		ServerHttpResponse response = exchange.getResponse();
		response.setStatusCode(status);
		response.getHeaders().setContentType(MediaType.APPLICATION_JSON);

		// 使用 I18N 获取国际化消息（WebFlux 无 LocaleContextHolder，显式传 Accept-Language 解析出的 Locale）
		String message = I18N.resolve(messageCode, exchange.getLocaleContext().getLocale());
		Result<Void> result = Result.error(code, message);

		try {
			byte[] bytes = objectMapper.writeValueAsBytes(result);
			DataBuffer buffer = response.bufferFactory().wrap(bytes);
			return response.writeWith(Mono.just(buffer));
		} catch (JacksonException e) {
			return response.setComplete();
		}
	}

	@Data
	public static class Config {
		/**
		 * 要求的权限级别，支持以下值：
		 * - "" 或 "NONE": 无需权限，直接放行
		 * - "LOGIN": 只需登录即可
		 * - "CUSTOMER": 仅顾客
		 * - "STAFF": 仅员工（平台员工 + 商户员工）
		 * - "MERCHANT": 仅商户员工（merchantId 非空）
		 * <p>
		 * 支持逗号分隔多个权限，满足其一即可，例如：
		 * - "MERCHANT,STAFF": 员工都可以访问
		 * - "CUSTOMER,STAFF": 所有登录用户都可以访问
		 * <p>
		 * <b>注意</b>：未识别的取值会抛 {@link IllegalArgumentException}，
		 * 从而<b>阻止网关启动</b>。这是有意的 fail-fast —— 拼错成 NONE 意味着整条路由裸奔，
		 * 远不如启动失败安全。改完路由配置后务必重启网关确认。
		 */
		private String requiredUserType = "";
		
		/**
		 * 缓存解析后的权限级别列表（懒加载，线程安全）
		 */
		private volatile Set<PermissionLevel> cachedLevels;
		
		/**
		 * 获取解析后的权限级别列表（带缓存）
		 * 
		 * @return 权限级别列表
		 */
		public Set<PermissionLevel> getRequiredLevels() {
			// 双重检查锁定，确保线程安全且只解析一次
			if (cachedLevels == null) {
				synchronized (this) {
					if (cachedLevels == null) {
						cachedLevels = parseRequiredLevels();
					}
				}
			}
			return cachedLevels;
		}
		
		/**
		 * 解析权限配置（使用高性能的 StringUtil.splitAsStringList）
		 * 
		 * @return 权限级别列表
		 * @throws IllegalArgumentException 配置了非法的权限级别时
		 */
		private Set<PermissionLevel> parseRequiredLevels() {
			if (requiredUserType == null || requiredUserType.trim().isEmpty()) {
				return Collections.emptySet();
			}
			
			// 使用 StringUtil.splitAsStringList 高性能分割
			List<String> parts = StringUtil.splitAsStringList(requiredUserType);
			if (parts.isEmpty()) {
				return Collections.emptySet();
			}
			Set<PermissionLevel> levels = new HashSet<>(parts.size());
			for (String part : parts) {
				String name = part.trim();
				if (name.isEmpty()) {
					continue;
				}
				// 拼错的权限级别若静默降级为 NONE，等于整条路由不鉴权。
				// 这属于严重配置错误，必须在启动时立即失败，而不是带病上线。
				levels.add(Arrays.stream(PermissionLevel.values())
						.filter(level -> level.name().equalsIgnoreCase(name))
						.findFirst()
						.orElseThrow(() -> new IllegalArgumentException(
								"非法的权限级别 requiredUserType: '" + name + "'，可选值: "
										+ Arrays.toString(PermissionLevel.values()))));
			}
			return levels;
		}
	}
}
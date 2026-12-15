package com.youyu.framework.idempotent.controller;

import com.youyu.common.exception.GenericErrorCode;

import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.i18n.AssertBusiness;
import com.youyu.common.model.Result;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.framework.idempotent.IdempotentService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 幂等 token 发放接口（通用）
 * <p>
 * 前端在提交写操作前，先调用 {@code GET /idempotent/token?scene=order:create} 获取一次性 token，
 * 再随业务请求一起提交。token 绑定当前登录用户与场景，有效期内仅可消费一次。
 * <p>
 * <b>必须登录</b>：发放 token 本质是「占用一次提交资格」，必须绑定到具体用户，
 * 否则未登录用户可无限囤积 token、且 token 无法做归属校验（A 用户的 token 会被 B 用户用）。
 * 由 {@link UserContextHolder#requireUserId()} 强制登录态，未登录抛 {@code BusinessFaultException}。
 * <p>
 * <b>频率保护</b>：单个用户领取 token 频率极低（一次提交对应一次领取），
 * 如需进一步防刷，可在网关或本接口上叠加 {@code @AntiShake} 或 IP 限流，本组件不内置。
 */
@RestController
@RequestMapping("/idempotent")
public class IdempotentController {

	private final IdempotentService idempotentService;

	public IdempotentController(IdempotentService idempotentService) {
		this.idempotentService = idempotentService;
	}

	/**
	 * 领取一次性幂等 token。
	 *
	 * @param scene 幂等场景标识（与 {@code @Idempotent} 注解的 scene 一致）
	 * @return token 字符串
	 */
	@GetMapping("/token")
	public Result<String> token(@RequestParam("scene") String scene) {
		AssertBusiness.assertTrueWithCode(scene != null && !scene.isBlank(),
				GenericErrorCode.CONFLICT, BaseI18nKey.IDEMPOTENT_SCENE_REQUIRED);
		// scene 直接参与 Redis key 拼接，限制长度与字符集，避免超长/特殊字符污染 key
		if (scene.length() > 64 || !scene.matches("[A-Za-z0-9:_-]+")) {
			throw BusinessFaultException.withKey(GenericErrorCode.CONFLICT, BaseI18nKey.IDEMPOTENT_SCENE_INVALID);
		}
		long userId = UserContextHolder.requireUserId();
		String token = idempotentService.issueToken(userId, scene);
		return Result.success(token);
	}
}

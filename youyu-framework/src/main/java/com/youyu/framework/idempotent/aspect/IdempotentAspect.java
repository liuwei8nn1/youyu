package com.youyu.framework.idempotent.aspect;

import com.youyu.framework.context.UserContextHolder;
import com.youyu.framework.idempotent.IdempotentService;
import com.youyu.framework.idempotent.annotation.Idempotent;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.expression.Expression;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;

/**
 * 幂等校验切面
 * <p>
 * 流程：
 * 1. 解析 {@link Idempotent} 注解，从参数中通过 SpEL 提取 token；
 * 2. 取当前登录用户，调用 {@link IdempotentService#consumeToken} 一次性消费 token；
 * 3. 消费成功（首次提交）放行执行目标方法；失败（重复提交）抛 {@code BusinessFaultException}（业务码 409001）。
 * <p>
 * 切面优先级高于事务切面，保证重复请求在开启事务之前就被拒绝，避免重复写库。
 * 注意：只对 Spring 代理调用生效，同类内部 {@code this.method()} 自调用不会进入切面。
 */
@Slf4j
@Aspect
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class IdempotentAspect {

	private static final SpelExpressionParser SPEL_PARSER = new SpelExpressionParser();

	private final IdempotentService idempotentService;

	public IdempotentAspect(IdempotentService idempotentService) {
		this.idempotentService = idempotentService;
	}

	@Around("@annotation(idempotent)")
	public Object around(ProceedingJoinPoint joinPoint, Idempotent idempotent) throws Throwable {
		// 幂等必须绑定用户，未登录直接拒绝（token 也无法归属校验）
		long userId = UserContextHolder.requireUserId();

		String token = extractToken(joinPoint, idempotent);
		// 一次性消费：重复提交或 token 非法时抛 BusinessFaultException（业务码 409001）；minInterval 为场景级参数，从注解传入
		idempotentService.consumeToken(userId, idempotent.scene(), token, idempotent.minInterval());

		return joinPoint.proceed();
	}

	/**
	 * 从方法参数中通过 SpEL 提取幂等 token。
	 */
	private String extractToken(ProceedingJoinPoint joinPoint, Idempotent idempotent) {
		MethodSignature signature = (MethodSignature) joinPoint.getSignature();
		String[] paramNames = signature.getParameterNames();
		Object[] args = joinPoint.getArgs();

		StandardEvaluationContext context = new StandardEvaluationContext();
		if (paramNames != null) {
			for (int i = 0; i < paramNames.length; i++) {
				context.setVariable(paramNames[i], args[i]);
			}
		}
		Expression expression = SPEL_PARSER.parseExpression(idempotent.tokenExpression());
		Object value = expression.getValue(context);
		return value == null ? null : value.toString();
	}
}

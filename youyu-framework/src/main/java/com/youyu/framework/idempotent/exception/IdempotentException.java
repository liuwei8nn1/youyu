package com.youyu.framework.idempotent.exception;

import com.youyu.common.exception.DomainException;
import com.youyu.common.model.Result;

/**
 * 幂等校验失败异常（重复提交 / token 非法 / 脚本秒提交）
 * <p>
 * 继承 {@link DomainException}：由全局异常处理器按业务异常处理，
 * 返回 code=409001（冲突）、只记 warn 日志，不打印堆栈。
 */
public class IdempotentException extends DomainException {

	/** 幂等冲突错误码 */
	public static final String CODE = "409001";

	public IdempotentException(String message) {
		super(CODE, message);
	}
}

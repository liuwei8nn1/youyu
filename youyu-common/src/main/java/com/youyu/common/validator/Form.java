package com.youyu.common.validator;

import java.io.Serializable;
import com.youyu.common.exception.ClientFaultException;

/**
 * 表单接口
 * <p>
 * 所有需要验证的表单类都应该实现此接口，并只保留一个钩子：{@link #validate()}。
 * <p>
 * 以前的 {@code preHandle} / {@code postHandle} 挂在 {@link FormValidator}（一个 {@code ConstraintValidator}）
 * 里，会在校验期改对象状态 —— 而 Hibernate 对校验器的契约是「轻量、幂等、无副作用」，
 * 同一对象被校验两次时派生字段就会算两遍。两个钩子在全仓库零实现，直接删除：
 * 数据清洗写在 Controller / ApplicationService，派生字段在模型构造时算。
 * <p>
 * <b>实现类必须自己标 {@link CheckForm}</b>：本接口刻意不加该注解 ——
 * 注解标在接口上会让每个实现被校验两遍（类上和接口上的约束都会被 Hibernate Validator 收集），
 * 表现为错误文案重复两遍。
 * <p>
 * 使用示例：
 * <pre>{@code
 * @CheckForm
 * public class RegisterRequest implements Form {
 *     @Check
 *     @Size(min = 3, max = 50)
 *     private String username;
 *
 *     @Check(required = false)
 *     @Email
 *     private String email;
 *
 *     @Override
 *     public void validate() {
 *         // 只做「字段之间」的契约校验；单字段规则交给注解，业务规则交给 AssertBusiness
 *         AssertParam.assertTrue(!username.equalsIgnoreCase(password), AuthI18nKey.AUTH_PASSWORD_SAME);
 *     }
 * }
 * }</pre>
 *
 * @see CheckForm 表单验证注解
 * @see FormHelper 表单辅助工具
 * @since 1.0
 */
public interface Form extends FormHelper, Serializable {

	/**
	 * 自定义验证：注解规则跑完之后调用，只允许做<b>契约级</b>校验。
	 * <p>
	 * 适用场景：多字段联合关系（两次密码是否一致、起止时间先后）、跨字段互斥。
	 * <p>
	 * <b>不要在这里做</b>：
	 * <ul>
	 *   <li>业务规则（库存是否充足、状态是否允许）→ 走 {@code AssertBusiness}，它属于 domain；</li>
	 *   <li>数据库查询（用户名是否已存在）→ 走 ApplicationService。api 层的 DTO 是跨服务契约，
	 *       让它查库等于让契约层依赖应用层。</li>
	 * </ul>
	 * 失败时抛 {@link ClientFaultException}（只传 i18n key），全局处理器渲染成 400。
	 */
	default void validate() {
	}

}

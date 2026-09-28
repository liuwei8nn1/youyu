package com.youyu.auth.api.model;

import java.lang.annotation.*;

/**
 * 菜单注解 - 用于按请求参数动态挑选权限码
 * <p>
 * <b>唯一有效的用法是写在 {@link Permission#menus()} 里</b>（即方法级）：
 * <pre>{@code
 * @Permission(value = "order", menus = {
 *         @Menu(name = "已取消", args = {"status", "3"}, value = "order:cancel"),
 *         @Menu(name = "已完成", args = {"status", "4"}, value = "order:finish")
 * })
 * public Result<Void> updateStatus(@RequestParam("status") String status) {
 *     // status=3 -> 校验 "order:cancel"
 *     // status=4 -> 校验 "order:finish"
 * }
 * }</pre>
 * <p>
 * <b>不要</b>把 {@code @Menu} 标在方法参数上：{@link PermissionCodeResolver} 只读取
 * 方法上 {@code @Permission} 的 {@code menus} 属性，从不扫描方法参数，
 * 标在参数上不会产生任何效果。
 * <p>
 * 注意：{@code args} 的匹配值取自 {@code request.getParameter}，
 * 所以受检参数必须放在 URL query string 或 form data 里，
 * 放进 {@code @RequestBody} 的 JSON 是读不到的。
 */
@Target({ElementType.PARAMETER, ElementType.FIELD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface Menu {

	String DEFAULT_SUFFIX = "\0";

	/**
	 * 菜单名称
	 */
	String name();

	/**
	 * 菜单参数。例如：<code "1", " "1", "type", "1"} </code>
	 * 注意：* 表示任意非null, "" 表示null, 其他表示精确匹配
	 */
	String[] args() default {};

	/**
	 * 权限码后缀
	 * <pre>
	 * 存在多个menu，且没有配置suffix，则从第二个开始默认使用数组下标标识，固定通过 “-”分隔
	 *
	 * 数据库 permission_code 字段写入 -$suffix 区别
	 * </pre>
	 */
	String suffix() default DEFAULT_SUFFIX;

	/**
	 * 权限码
	 */
	String value() default "";

}
package com.youyu.common.validator;

import java.beans.*;
import java.lang.annotation.Annotation;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

import com.youyu.common.util.ObjUtil;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.ConstraintValidatorContext.ConstraintViolationBuilder;
import lombok.extern.slf4j.Slf4j;

import org.apache.commons.lang3.reflect.FieldUtils;

/**
 * 表单校验器：一个 {@code ConstraintValidator}，只做「读字段、跑规则、产出约束违规」。
 * <p>
 * <b>不修改对象状态</b>：{@link Form} 上的 {@code preHandle} / {@code postHandle} 已经删除，
 * 校验期间只读字段（{@code Trim} / {@code WordCase} 这类会改值的规则改为只改上下文副本）。
 * <p>
 * <b>产出方式</b>：不抛异常，而是把每条错误建成一条约束违规（带字段路径），
 * 由 Spring 抛 {@code MethodArgumentNotValidException} → 全局处理器渲染成 400。
 * 从 {@code isValid} 里直接抛异常会被 Hibernate 包成 {@code ValidationException}（HV000028），
 * 落进兜底 500，把参数错误误报成服务端故障。
 */
@Slf4j
public class FormValidator implements ConstraintValidator<CheckForm, Object> {

	protected CheckForm check;

	private static Predicate<String> anonymousFieldMatcher = FormValidator::isAnonymousField;

	/**
	 * 设置匿名字段匹配器
	 *
	 * @param mater 字段名匹配器，用于判断字段是否应该被跳过
	 */
	public static void setAnonymousFieldMatcher(Predicate<String> mater) {
		anonymousFieldMatcher = Objects.requireNonNull(mater);
	}

	/**
	 * 判断指定字段是否应该跳过日志记录
	 *
	 * @param fieldName 要检查的字段名
	 * @return 如果字段应该跳过则返回 true，否则返回 false
	 */
	public static boolean shouldSkip(String fieldName) {
		return anonymousFieldMatcher.test(fieldName);
	}

	/**
	 * 判断指定名称是否为匿名字段
	 *
	 * @param name 要检查的字段名称
	 * @return 如果是匿名字段（密码相关）则返回 true，否则返回 false
	 */
	public static boolean isAnonymousField(final String name) {
		return "password".equals(name) || name.endsWith("Pwd");
	}

	public void initialize(CheckForm constraint) {
		check = constraint;
	}

	public boolean isValid(Object obj, ConstraintValidatorContext context) {
		context.disableDefaultConstraintViolation();
		if (obj == null) {
			if (check.notNull()) {
				context.buildConstraintViolationWithTemplate(ValidateError.resolveRequiredError(check.key()))
						.addConstraintViolation();
				return false;
			}
			return true;
		}
		return validate(obj, check, context);
	}

	public static boolean validate(Object obj, CheckForm check, ConstraintValidatorContext context) {
		BeanInfo beanInfo;
		try {
			beanInfo = BeanInfo.of(obj.getClass(), check);
		} catch (Exception e) {
			// 反射/内省失败是校验器自身的问题，不是用户传错参数：必须 500，不能伪装成 400
			throw new IllegalStateException("构建表单校验元信息失败: " + obj.getClass().getName(), e);
		}
		ValidateContext.ValidateItem root = new ValidateContext.ValidateItem(beanInfo.root, obj);
		Map<String, ValidateContext.ValidateItem> items = new LinkedHashMap<>(beanInfo.items.size(), 1F);
		for (Map.Entry<String, ValidateContext.ValidateItemInfo> entry : beanInfo.items.entrySet()) {
			items.put(entry.getKey(), new ValidateContext.ValidateItem(entry.getValue()));
		}
		ValidateContext.DefaultValidateContext ctx = new ValidateContext.DefaultValidateContext(root, items);
		boolean stop = false;
		final boolean debugEnabled = log.isDebugEnabled();
		for (Map.Entry<String, ValidateContext.ValidateItem> entry : items.entrySet()) {
			ValidateContext.ValidateItem item = entry.getValue();
			ctx.setCurrent(item);
			Object val = item.getFieldValue(obj);
			if (debugEnabled) {
				String name = item.getInfo().getName();
				// 如果是敏感字段（比如 密码、证件号码 等），在 DEBUG 级别 默认匿名化处理，显示为 <***>，只有在 TRACE 级别才显示完整数据
				if (anonymousFieldMatcher.test(name)) {
					if (log.isTraceEnabled()) {
						log.trace("开始校验：【{}】 = {}", name, val);
					} else {
						log.debug("开始校验：【{}】 = <***>", name);
					}
				} else {
					log.debug("开始校验：【{}】 = {}", name, val);
				}
			}
			if (val == null || (val instanceof CharSequence && val.toString().isEmpty())) {
				if (item.getInfo().required) {
					ctx.addError(() -> ValidateError.resolveRequiredError(ctx.getCurrentLabelKey()));
					if (debugEnabled) {
						log.debug("\t\t{} 执行校验结果：{}", "@Check.required", RuleValidator.Result.NO);
					}
					stop = true;
				}
			} else {
				for (ValidateContext.AnnotatedValidatorEntry v : item.getInfo().getToValidates()) {
					ctx.setCurrentEntry(v);
					if (debugEnabled) {
						log.debug("\t\t开始执行校验规则：{}", v.getRule().annotationType().getSimpleName());
					}
					RuleValidator<?, Object> validator = v.getValidator();
					RuleValidator.Result result = validator.validate(item.val, ctx);
					if (debugEnabled) {
						log.debug("\t\t{} 执行校验结果：{}", v.getRule().annotationType().getSimpleName(), result);
					}
					if (result != RuleValidator.Result.YES) {
						if (result == RuleValidator.Result.NO) {
							stop = true;
						}
						break;
					}
				}
			}
			if (stop) {
				break;
			}
		}
		List<ValidateContext.FieldError> errors = ctx.getFieldErrors();
		if (!errors.isEmpty()) {
			addViolations(context, errors);
			return false;
		}
		if (obj instanceof Form form) {
			// validate() 抛 ClientFaultException 直接向上：Hibernate 会包一层 ValidationException，
			// 全局处理器解包后按 Fault.CLIENT 渲染（400 + 文案在出口解析一次）。
			form.validate();
		}
		return true;
	}

	/**
	 * 每条错误建成一条约束违规，带上字段路径。
	 * <p>
	 * 只取第一条是上一版的缺陷：前端改一个字段提交一次，逐条试错。字段路径来自
	 * {@link ValidateContext.FieldError}，排障时日志里能直接看出错在哪个字段。
	 */
	private static void addViolations(ConstraintValidatorContext context, List<ValidateContext.FieldError> errors) {
		for (ValidateContext.FieldError error : errors) {
			ConstraintViolationBuilder builder = context.buildConstraintViolationWithTemplate(error.message().get());
			if (error.field() == null || error.field().isBlank()) {
				builder.addConstraintViolation();
			} else {
				builder.addPropertyNode(error.field()).addConstraintViolation();
			}
		}
	}

	public static class BeanInfo {

		public final ValidateContext.ValidateItemInfo root;
		public final Map<String, ValidateContext.ValidateItemInfo> items;

		static final Map<Class<?>, BeanInfo> cache = new ConcurrentHashMap<>();

		public BeanInfo(ValidateContext.ValidateItemInfo root, Map<String, ValidateContext.ValidateItemInfo> items) {
			this.root = root;
			this.items = items;
		}

		public static BeanInfo of(Class<?> clazz, CheckForm check) throws NoSuchMethodException, IllegalAccessException, InvocationTargetException, InstantiationException, IntrospectionException {
			return cache.computeIfAbsent(clazz, c -> {
				try {
					return buildBeanInfo(c, check);
				} catch (ReflectiveOperationException | IntrospectionException e) {
					throw new IllegalStateException("构建表单校验元信息失败: " + c.getName(), e);
				}
			});
		}

		/**
		 * 收集参与校验的字段：<b>带任意规则注解（{@link Rule} 元注解）的字段自动参与，{@code @Check} 只做覆盖</b>。
		 * <p>
		 * 上一版只收 {@code @Check} 字段，结果是「写了 {@code @NotEmpty} 但忘了 {@code @Check}」的字段
		 * 静默不校验 —— 校验规则看着有、实际不生效，比报错难查得多。
		 * <p>
		 * 必填的推导：写了 {@code @Check} 就听它的；没写则「带 {@code @NotEmpty} 才算必填」，
		 * 其余情况视为「填了才校验」（{@code @Email} / {@code @Size} 这类格式规则的通常语义）。
		 */
		protected static BeanInfo buildBeanInfo(Class<?> clazz, CheckForm check) throws IntrospectionException, ReflectiveOperationException {
			ValidateContext.ValidateItemInfo rootInfo = new ValidateContext.ValidateItemInfo(clazz, check.key(), check.notNull());
			final Map<String, Method> getters = gettersByName(clazz);
			Map<String, ValidateContext.ValidateItemInfo> items = new LinkedHashMap<>();
			final List<ValidateContext.AnnotatedValidatorEntry> list = new ArrayList<>(5);
			for (Field field : FieldUtils.getAllFields(clazz)) {
				if (Modifier.isStatic(field.getModifiers())) {
					continue;
				}
				Method getter = getters.get(field.getName());
				Check fieldCheck = field.getAnnotation(Check.class);
				if (fieldCheck == null && getter != null) {
					fieldCheck = getter.getAnnotation(Check.class);
				}
				extractRules(list, field.getAnnotations());
				if (getter != null) {
					extractRules(list, getter.getAnnotations());
				}
				if (fieldCheck == null && list.isEmpty()) {
					continue;
				}
				boolean required = fieldCheck != null ? fieldCheck.required()
						: field.isAnnotationPresent(NotEmpty.class);
				String labelKey = fieldCheck == null ? null : fieldCheck.key();
				items.put(field.getName(), new ValidateContext.ValidateItemInfo(field, labelKey, required,
						list.toArray(new ValidateContext.AnnotatedValidatorEntry[0])));
				list.clear();
			}
			return new BeanInfo(rootInfo, items);
		}

		/** 字段名 → getter，用来支持把 {@code @Check}/{@code @Email} 标在 getter 上的写法 */
		private static Map<String, Method> gettersByName(Class<?> clazz) throws IntrospectionException {
			final PropertyDescriptor[] pds = Introspector.getBeanInfo(clazz).getPropertyDescriptors();
			final Map<String, Method> getters = new HashMap<>(pds.length, 1F);
			for (PropertyDescriptor pd : pds) {
				if ("class".equals(pd.getName()) || pd.getReadMethod() == null) {
					continue;
				}
				getters.put(pd.getName(), pd.getReadMethod());
			}
			return getters;
		}

		protected static void extractRules(List<ValidateContext.AnnotatedValidatorEntry> list, Annotation[] annotations) throws ReflectiveOperationException {
			for (Annotation a : annotations) {
				Rule rule = a.annotationType().getAnnotation(Rule.class);
				if (rule != null) {
					Class<? extends RuleValidator<Annotation, Object>>[] vClasses = ObjUtil.castType(rule.value());
					for (Class<? extends RuleValidator<Annotation, Object>> vClass : vClasses) {
						RuleValidator<Annotation, Object> validator = vClass.getConstructor().newInstance();
						list.add(new ValidateContext.AnnotatedValidatorEntry(a, validator));
					}
				}
			}
		}

	}

}

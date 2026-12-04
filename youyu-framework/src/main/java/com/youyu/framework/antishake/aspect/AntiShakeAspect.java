package com.youyu.framework.antishake.aspect;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.i18n.I18N;
import com.youyu.common.util.JsonUtil;
import com.youyu.framework.antishake.cache.AntiShakeCache;
import com.youyu.framework.antishake.cache.impl.CaffeineAntiShakeCache;
import com.youyu.framework.antishake.cache.impl.RedisAntiShakeCache;
import com.youyu.framework.antishake.annotation.AntiShake;
import com.youyu.framework.antishake.annotation.CacheType;
import com.youyu.framework.antishake.exception.AntiShakeException;
import com.youyu.framework.cache.redis.RedisKeys;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.common.context.UserInfo;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.digest.DigestUtils;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.expression.Expression;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;

/**
 * 参数级短窗口去重切面
 * <p>
 * 流程：
 * 1. 解析 @AntiShake，生成 key：{@code yy:antishake:{app}:{prefix}:{identity}:{suffix}}；
 * 2. 按 cacheType 选择本地或 Redis 实现，原子占位；
 * 3. 占位失败抛出 {@link AntiShakeException}（code=429，warn 日志，无堆栈）；
 * 4. 占位成功执行目标方法。
 * <p>
 * 切面优先级高于事务切面，保证重试请求在开启事务之前就被拒绝。
 * 注意：只对 Spring 代理调用生效，同类内部 {@code this.method()} 自调用不会进入切面。
 */
@Slf4j
@Aspect
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class AntiShakeAspect {

    /**
     * SpEL 表达式解析器缓存（避免重复创建）
     */
    private static final Map<String, Expression> EXPRESSION_CACHE = new ConcurrentHashMap<>();
    private static final SpelExpressionParser SPEL_PARSER = new SpelExpressionParser();
    private static final int MAX_SUFFIX_LENGTH = 64;

    private final CaffeineAntiShakeCache caffeineAntiShakeCache;
    private final RedisAntiShakeCache redisAntiShakeCache;
    private final AntiShakeCache defaultAntiShakeCache;
    private final String appName;

    public AntiShakeAspect(CaffeineAntiShakeCache caffeineAntiShakeCache,
                           RedisAntiShakeCache redisAntiShakeCache,
                           @Qualifier("defaultAntiShakeCache") AntiShakeCache defaultAntiShakeCache,
                           String appName) {
        this.caffeineAntiShakeCache = caffeineAntiShakeCache;
        this.redisAntiShakeCache = redisAntiShakeCache;
        this.defaultAntiShakeCache = defaultAntiShakeCache;
        this.appName = sanitize(appName == null || appName.isBlank() ? "app" : appName);
    }

    @Around("@annotation(antiShake)")
    public Object around(ProceedingJoinPoint joinPoint, AntiShake antiShake) throws Throwable {
        if (antiShake.intervalMs() <= 0) {
            throw new IllegalArgumentException(I18N.msg(BaseI18nKey.ANTISHAKE_INTERVAL_INVALID, antiShake.intervalMs()));
        }

        String key = generateKey(joinPoint, antiShake);
        AntiShakeCache cache = getAntiShakeCache(antiShake.cacheType());

        if (!cache.tryAcquire(key, antiShake.intervalMs())) {
            log.warn("防抖拦截：key={}, 方法={}", key, joinPoint.getSignature().toShortString());
            throw new AntiShakeException(I18N.msg(BaseI18nKey.ANTI_SHAKE_LIMIT));
        }

        try {
            return joinPoint.proceed();
        } catch (RuntimeException e) {
            throw e;
        } catch (Throwable e) {
            log.error("防抖方法执行异常：key={}", key, e);
            throw new RuntimeException(e);
        }
    }

    /**
     * 生成防抖 key：应用名 + 业务前缀 + 身份 + 参数后缀
     */
    private String generateKey(ProceedingJoinPoint joinPoint, AntiShake antiShake) {
        String suffix = generateSuffix(joinPoint, antiShake);
        String identity = antiShake.includeIdentity() ? resolveIdentity() : "none";
        return RedisKeys.calcAntiShakeKey(appName, sanitize(antiShake.keyPrefix()), identity, suffix);
    }

    /**
     * 参数后缀：优先 SpEL，其次自动生成
     */
    private String generateSuffix(ProceedingJoinPoint joinPoint, AntiShake antiShake) {
        String suffix;
        if (antiShake.keyExpression() != null && !antiShake.keyExpression().isEmpty()) {
            suffix = parseSpELExpression(joinPoint, antiShake.keyExpression());
        } else if (antiShake.useAutoKey()) {
            suffix = generateAutoKey(joinPoint);
        } else {
            throw new IllegalArgumentException(I18N.msg(BaseI18nKey.ANTISHAKE_KEY_REQUIRED));
        }
        return compact(suffix);
    }

    /**
     * 当前身份：优先 userId，其次 merchantId，都取不到时归为匿名
     */
    private String resolveIdentity() {
        Long userId = UserContextHolder.getUserId();
        if (userId != null) {
            return "u" + userId;
        }
        Long merchantId = UserContextHolder.getMerchantId();
        if (merchantId != null && merchantId != UserInfo.PLATFORM_MERCHANT_ID) {
            return "m" + merchantId;
        }
        return "anon";
    }

    /**
     * 解析 SpEL 表达式
     */
    private String parseSpELExpression(ProceedingJoinPoint joinPoint, String expression) {
        try {
            MethodSignature signature = (MethodSignature) joinPoint.getSignature();
            String[] paramNames = signature.getParameterNames();
            if (paramNames == null || paramNames.length == 0) {
                throw new IllegalStateException("@AntiShake 无法获取参数名，请确认编译时开启 -parameters");
            }
            Object[] args = joinPoint.getArgs();

            StandardEvaluationContext context = new StandardEvaluationContext();
            for (int i = 0; i < paramNames.length; i++) {
                context.setVariable(paramNames[i], args[i]);
            }

            Expression spELExpression = EXPRESSION_CACHE.computeIfAbsent(expression, SPEL_PARSER::parseExpression);
            String result = spELExpression.getValue(context, String.class);
            if (result == null || result.isEmpty()) {
                throw new IllegalArgumentException(I18N.msg(BaseI18nKey.ANTISHAKE_SPEL_EMPTY, expression));
            }
            return result;
        } catch (IllegalStateException | IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            log.error("SpEL 表达式解析失败：expression={}", expression, e);
            throw new IllegalArgumentException(I18N.msg(BaseI18nKey.ANTISHAKE_SPEL_PARSE_FAILED, expression), e);
        }
    }

    /**
     * 自动生成后缀（基于方法签名 + 参 hash）
     */
    private String generateAutoKey(ProceedingJoinPoint joinPoint) {
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        String methodName = signature.getDeclaringTypeName() + "." + signature.getName();
        try {
            return methodName + ":" + DigestUtils.md5Hex(JsonUtil.toJson(joinPoint.getArgs()));
        } catch (Exception e) {
            throw new IllegalArgumentException(
                    I18N.msg(BaseI18nKey.ANTISHAKE_SERIALIZE_FAILED, methodName), e);
        }
    }

    /**
     * 规范化片段：去掉控制字符；过长时取 SHA-256 前 32 位，避免超长 Redis Key
     */
    private String compact(String value) {
        if (value == null || value.isEmpty()) {
            throw new IllegalArgumentException(I18N.msg(BaseI18nKey.ANTISHAKE_KEY_FRAGMENT_EMPTY));
        }
        String cleaned = value.replaceAll("\\p{Cntrl}", "");
        if (cleaned.length() > MAX_SUFFIX_LENGTH) {
            return DigestUtils.sha256Hex(cleaned).substring(0, 32);
        }
        return cleaned;
    }

    /**
     * 去掉 Key 中的空白与控制字符
     */
    private String sanitize(String value) {
        if (value == null) {
            return "";
        }
        return value.replaceAll("\\s|\\p{Cntrl}", "_");
    }

    /**
     * 获取防抖缓存实现
     */
    private AntiShakeCache getAntiShakeCache(CacheType cacheType) {
        return switch (cacheType) {
            case LOCAL -> caffeineAntiShakeCache;
            case REDIS -> redisAntiShakeCache;
            case DEFAULT -> defaultAntiShakeCache;
        };
    }
}

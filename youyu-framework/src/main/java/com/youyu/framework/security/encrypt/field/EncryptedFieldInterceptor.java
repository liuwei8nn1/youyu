package com.youyu.framework.security.encrypt.field;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.youyu.common.crypto.CryptoException;
import com.youyu.common.crypto.EncryptedField;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.executor.resultset.ResultSetHandler;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.plugin.Intercepts;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.plugin.Signature;
import org.apache.ibatis.session.ResultContext;
import org.apache.ibatis.session.ResultHandler;
import org.apache.ibatis.session.RowBounds;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 数据库字段加解密拦截器（影子字段方案）
 * <p>
 * {@link EncryptedField} 标注在<b>明文</b>字段上，通过 {@code cipherField} 指向<b>密文</b>字段：
 * <ul>
 *   <li>{@link Executor#update}：insert / update 前，读明文字段加密后写入密文字段，
 *       由 MyBatis-Plus 将密文字段落库；明文字段全程不被改动；</li>
 *   <li>{@link Executor#query}：带 {@link ResultHandler} 的流式查询，包装 handler 每行回调前解密；</li>
 *   <li>{@link ResultSetHandler#handleResultSets}：普通查询结果返回后，读密文字段解密后写回明文字段
 *       （支持 List / 数组 / Map / IPage）。</li>
 * </ul>
 * <p>
 * <b>不处理 Wrapper 中的条件</b>：条件值是用户入参而非实体字段，改写它需要解析 SQL 语义，
 * 风险远大于收益。等值查询请调用 {@link FieldCryptoService#encryptForQuery}。
 */
@Intercepts({
        @Signature(type = Executor.class, method = "update", args = {MappedStatement.class, Object.class}),
        @Signature(type = Executor.class, method = "query",
                args = {MappedStatement.class, Object.class, RowBounds.class, ResultHandler.class}),
        @Signature(type = ResultSetHandler.class, method = "handleResultSets", args = {Statement.class})
})
public class EncryptedFieldInterceptor implements Interceptor {

    /** 递归深度上限，防止对象图异常时无限下钻 */
    private static final int MAX_DEPTH = 8;

    /** 类 -> 字段元数据（加密字段 + 普通字段），构建时一次性 setAccessible */
    private static final ConcurrentMap<Class<?>, FieldMeta> FIELD_META_CACHE = new ConcurrentHashMap<>();

    private final FieldCryptoService crypto;

    public EncryptedFieldInterceptor(FieldCryptoService crypto) {
        this.crypto = crypto;
    }

    @Override
    public Object intercept(Invocation invocation) throws Throwable {
        if (invocation.getTarget() instanceof Executor) {
            Object[] args = invocation.getArgs();
            if ("update".equals(invocation.getMethod().getName())) {
                encryptValue(args[1], new IdentityHashMap<>(), 0);
                return invocation.proceed();
            }
            // 带 ResultHandler 的查询（如 BaseDao.selectOne 的流式处理）不经过 handleResultSets，
            // 只能在行回调时逐条解密
            if (args[3] instanceof ResultHandler<?> handler) {
                args[3] = new DecryptingResultHandler(handler);
            }
            return invocation.proceed();
        }
        Object result = invocation.proceed();
        decryptValue(result, new IdentityHashMap<>(), 0);
        return result;
    }

    /**
     * 包装业务 ResultHandler：每行交给业务前先解密
     */
    private final class DecryptingResultHandler implements ResultHandler<Object> {

        private final ResultHandler<Object> delegate;

        @SuppressWarnings("unchecked")
        private DecryptingResultHandler(ResultHandler<?> delegate) {
            this.delegate = (ResultHandler<Object>) delegate;
        }

        @Override
        public void handleResult(ResultContext<?> context) {
            decryptValue(context.getResultObject(), new IdentityHashMap<>(), 0);
            delegate.handleResult(context);
        }
    }

    /**
     * 单个加密字段的配对信息：明文字段（带注解）与密文字段（cipherField 指向）
     */
    private static final class EncryptedFieldMeta {

        private final Field plainField;

        private final Field cipherField;

        private final String context;

        private final boolean deterministic;

        private EncryptedFieldMeta(Field plainField, Field cipherField, String context, boolean deterministic) {
            this.plainField = plainField;
            this.cipherField = cipherField;
            this.context = context;
            this.deterministic = deterministic;
        }
    }

    /**
     * 类的字段元数据：加密字段（配对信息）与普通字段分离
     */
    private static final class FieldMeta {

        private final EncryptedFieldMeta[] encrypted;

        private final Field[] plain;

        private FieldMeta(EncryptedFieldMeta[] encrypted, Field[] plain) {
            this.encrypted = encrypted;
            this.plain = plain;
        }
    }

    private void encryptValue(Object value, Map<Object, Boolean> visited, int depth) {
        if (value == null || depth > MAX_DEPTH) {
            return;
        }
        if (value instanceof Wrapper<?>) {
            return;
        }
        if (value instanceof Map<?, ?> map) {
            for (Object item : map.values()) {
                encryptValue(item, visited, depth + 1);
            }
            return;
        }
        if (value instanceof Collection<?> collection) {
            for (Object item : collection) {
                encryptValue(item, visited, depth + 1);
            }
            return;
        }
        if (value instanceof IPage<?> page) {
            encryptValue(page.getRecords(), visited, depth + 1);
            return;
        }
        Class<?> type = value.getClass();
        if (type.isArray()) {
            for (int i = 0, length = Array.getLength(value); i < length; i++) {
                encryptValue(Array.get(value, i), visited, depth + 1);
            }
            return;
        }
        if (isLeaf(type) || visited.put(value, Boolean.TRUE) != null) {
            return;
        }
        FieldMeta meta = fieldMetaOf(type);
        for (EncryptedFieldMeta fieldMeta : meta.encrypted) {
            String plaintext = (String) readRequired(fieldMeta.plainField, value);
            write(fieldMeta.cipherField, value, crypto.encrypt(plaintext, fieldMeta.context, fieldMeta.deterministic));
        }
        for (Field field : meta.plain) {
            Object fieldValue = readQuietly(field, value);
            if (fieldValue != null) {
                encryptValue(fieldValue, visited, depth + 1);
            }
        }
    }

    private void decryptValue(Object value, Map<Object, Boolean> visited, int depth) {
        if (value == null || depth > MAX_DEPTH) {
            return;
        }
        if (value instanceof Map<?, ?> map) {
            for (Object item : map.values()) {
                decryptValue(item, visited, depth + 1);
            }
            return;
        }
        if (value instanceof Collection<?> collection) {
            for (Object item : collection) {
                decryptValue(item, visited, depth + 1);
            }
            return;
        }
        if (value instanceof IPage<?> page) {
            decryptValue(page.getRecords(), visited, depth + 1);
            return;
        }
        Class<?> type = value.getClass();
        if (type.isArray()) {
            for (int i = 0, length = Array.getLength(value); i < length; i++) {
                decryptValue(Array.get(value, i), visited, depth + 1);
            }
            return;
        }
        if (isLeaf(type) || visited.put(value, Boolean.TRUE) != null) {
            return;
        }
        FieldMeta meta = fieldMetaOf(type);
        for (EncryptedFieldMeta fieldMeta : meta.encrypted) {
            String stored = (String) readRequired(fieldMeta.cipherField, value);
            write(fieldMeta.plainField, value, crypto.decrypt(stored, fieldMeta.context));
        }
        for (Field field : meta.plain) {
            Object fieldValue = readQuietly(field, value);
            if (fieldValue != null) {
                decryptValue(fieldValue, visited, depth + 1);
            }
        }
    }

    /**
     * 收集类及其父类的实例字段，分离加密字段（配对）与普通字段并一次性 setAccessible
     */
    private static FieldMeta fieldMetaOf(Class<?> type) {
        return FIELD_META_CACHE.computeIfAbsent(type, key -> {
            Map<String, Field> fieldsByName = new HashMap<>();
            List<Field> allFields = new ArrayList<>();
            for (Class<?> current = key; current != null && current != Object.class; current = current.getSuperclass()) {
                for (Field field : current.getDeclaredFields()) {
                    if (field.isSynthetic() || Modifier.isStatic(field.getModifiers())) {
                        continue;
                    }
                    field.trySetAccessible();
                    allFields.add(field);
                    fieldsByName.putIfAbsent(field.getName(), field);
                }
            }
            List<EncryptedFieldMeta> encrypted = new ArrayList<>();
            List<Field> plain = new ArrayList<>();
            for (Field field : allFields) {
                EncryptedField annotation = field.getAnnotation(EncryptedField.class);
                if (annotation == null) {
                    plain.add(field);
                    continue;
                }
                requireString(field, key);
                String cipherName = annotation.cipherField();
                if (cipherName == null || cipherName.isEmpty()) {
                    throw new CryptoException("@EncryptedField 必须指定 cipherField: "
                            + key.getName() + "#" + field.getName());
                }
                Field cipherField = fieldsByName.get(cipherName);
                if (cipherField == null) {
                    throw new CryptoException("@EncryptedField.cipherField 指向的密文字段不存在: "
                            + key.getName() + "#" + cipherName);
                }
                requireString(cipherField, key);
                encrypted.add(new EncryptedFieldMeta(field, cipherField, annotation.context(), annotation.deterministic()));
            }
            return new FieldMeta(encrypted.toArray(new EncryptedFieldMeta[0]), plain.toArray(new Field[0]));
        });
    }

    private static void requireString(Field field, Class<?> type) {
        if (field.getType() != String.class) {
            throw new CryptoException("@EncryptedField 仅支持 String 字段: " + type.getName() + "#" + field.getName());
        }
    }

    /**
     * 叶子类型：无需继续下钻；JDK / Spring / MyBatis-Plus 等框架类型一律跳过，避免误改内部对象
     */
    private static boolean isLeaf(Class<?> type) {
        if (type.isPrimitive() || type.isEnum()
                || CharSequence.class.isAssignableFrom(type)
                || Number.class.isAssignableFrom(type)
                || type == Boolean.class || type == Character.class
                || java.time.temporal.TemporalAccessor.class.isAssignableFrom(type)
                || java.util.Date.class.isAssignableFrom(type)
                || type == java.util.UUID.class) {
            return true;
        }
        String name = type.getName();
        return name.startsWith("java.") || name.startsWith("javax.") || name.startsWith("jakarta.")
                || name.startsWith("sun.") || name.startsWith("jdk.")
                || name.startsWith("org.springframework.")
                || name.startsWith("com.baomidou.");
    }

    private static Object readRequired(Field field, Object target) {
        try {
            return field.get(target);
        } catch (ReflectiveOperationException | RuntimeException e) {
            throw new CryptoException("加密字段读取失败: " + field, e);
        }
    }

    private static Object readQuietly(Field field, Object target) {
        try {
            return field.get(target);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    private static void write(Field field, Object target, Object value) {
        try {
            field.set(target, value);
        } catch (ReflectiveOperationException | RuntimeException e) {
            throw new CryptoException("加密字段写回失败: " + field, e);
        }
    }
}

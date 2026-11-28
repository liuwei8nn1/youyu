package com.youyu.common.crypto;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 数据库字段加密标记（影子字段方案）
 * <p>
 * 标注在 DO 的<b>明文</b> String 字段上：该字段配 {@code @TableField(exist = false)} 不落库，
 * 密文写入 {@link #cipherField()} 指定的影子字段（配 {@code @TableField("列名")} 落库）。
 * MyBatis 拦截器在写入前把明文加密写入密文字段，查询后把密文解密写回明文字段，
 * 业务代码读写的始终是明文字段，密文字段由框架维护、业务不应直接读。
 * <p>
 * 使用约束：
 * <ul>
 *   <li>{@link #context()} 必须全局唯一且<b>永久不变</b>，建议 {@code 模块.表.字段}，
 *       如 {@code user.profile.phone}。它是密钥派生参数，一旦修改旧密文将无法解密；</li>
 *   <li>需要等值查询 / 唯一索引的字段必须 {@link #deterministic()} = true，
 *       查询时用 {@code FieldCryptoService#encryptForQuery} 对入参做同样加密；</li>
 *   <li>明文、密文两个字段类型都必须是 String，且数据库列宽要能容纳密文（见使用文档）。</li>
 * </ul>
 */
@Documented
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
public @interface EncryptedField {

    /**
     * 密钥派生上下文，全局唯一且不可变更，建议 {@code 模块.表.字段}
     */
    String context();

    /**
     * 是否确定性加密
     * <p>
     * true：同一明文每次加密得到相同密文，可做等值查询与唯一索引；
     * false：随机 IV，安全性更高，但只能整行读取后解密，不能按该字段查询。
     */
    boolean deterministic() default false;

    /**
     * 密文字段名（影子字段方案必填）
     * <p>
     * 指向与当前明文字段配对的密文字段，该字段用 {@code @TableField("列名")} 落库。
     * 拦截器加密时读当前明文字段、写入该密文字段；解密时读该密文字段、写回当前明文字段。
     */
    String cipherField() default "";
}

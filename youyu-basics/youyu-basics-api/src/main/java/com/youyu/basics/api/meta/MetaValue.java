package com.youyu.basics.api.meta;

/**
 * meta 配置值契约。
 * <p>
 * 每种配置的值类型都实现本接口，服务端写入前会按 {@link MetaType#getValueType()} 反序列化，
 * 然后统一调用 {@link #validate()}：
 * <ul>
 *   <li>JSON 结构校验由 Jackson 完成（字段类型、必需字段等）</li>
 *   <li>业务校验写在具体值类的 {@link #validate()} 里（手机号、时间格式、区间等）</li>
 * </ul>
 * {@link #validate()} 抛 {@link IllegalArgumentException} 表示入参不合法，由全局异常处理器回 400；
 * 不抛异常即通过。没有额外规则的类型用默认空实现即可。
 */
public interface MetaValue {

    /**
     * 业务校验（默认无规则）。
     */
    default void validate() {
    }
}

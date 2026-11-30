package com.youyu.common.enums;

import lombok.Getter;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * 终端细类（登录端类型）
 * <p>
 * <b>值用字符串而不是序号</b>：这类字典会持续新增（小程序平台、鸿蒙 App……），
 * 序号在库里没有任何含义（{@code 3} 是什么端过两年没人记得），字符串 code 自解释，
 * 且与项目里 {@code yy_login_log.login_type}（存 {@code USERNAME}）的写法一致。
 * <p>
 * <b>由客户端上报，不靠 UA 判定</b>：只有端自己知道它是 H5、小程序还是 iOS App；
 * UA 里小程序固定是微信 webview、iPad 伪装成 Mac、F12 还能切设备模式。
 * 客户端传什么就存什么，仅用于展示与统计 —— 想拿它做登录策略，必须再用网关注入的
 * {@code YY-Client-Scene} 做交叉校验（本期未做）。
 * <p>
 * 与 {@link TerminalCategory} 组成两级：{@code WEB}/{@code APP}/{@code MINI}/{@code OTHER}
 * 用于筛选，本枚举的 label 用于展示。
 */
@Getter
public enum TerminalType implements ValueEnum<TerminalType, String> {

    /** 电脑网页（PC 浏览器） */
    WEB_PC("WEB_PC", TerminalCategory.WEB, "电脑网页"),

    /** 手机网页（H5） */
    WEB_H5("WEB_H5", TerminalCategory.WEB, "手机网页"),

    /** iOS App */
    APP_IOS("APP_IOS", TerminalCategory.APP, "iOS App"),

    /** Android App */
    APP_ANDROID("APP_ANDROID", TerminalCategory.APP, "Android App"),

    /** 微信小程序 */
    MINI_WECHAT("MINI_WECHAT", TerminalCategory.MINI, "微信小程序"),

    /** 支付宝小程序 */
    MINI_ALIPAY("MINI_ALIPAY", TerminalCategory.MINI, "支付宝小程序"),

    /** 未知：老数据或客户端未上报 */
    UNKNOWN("UNKNOWN", TerminalCategory.OTHER, "未知");

    private final String value;
    private final TerminalCategory category;
    private final String description;

    public static final TerminalType[] CACHE = values();

    TerminalType(String value, TerminalCategory category, String description) {
        this.value = value;
        this.category = category;
        this.description = description;
    }

    @Override
    public String getLabel() {
        return description;
    }

    /**
     * 根据 code 获取枚举
     *
     * @param value code（忽略大小写与首尾空白）
     * @return 细类，未匹配时返回 null
     */
    public static TerminalType of(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return ValueEnum.of(TerminalType.class, value.trim().toUpperCase(Locale.ROOT));
    }

    /**
     * 按大类取细类，用于「按大类筛选」时展开成 {@code IN (...)}
     *
     * @param category 大类
     * @return 该大类下的细类 code 列表
     */
    public static List<String> codesOf(TerminalCategory category) {
        if (category == null) {
            return List.of();
        }
        return Arrays.stream(CACHE)
                .filter(type -> type.category == category)
                .map(TerminalType::getValue)
                .toList();
    }

    /**
     * 落库前的归一：非法/为空一律记 {@link #UNKNOWN}，不写 null（否则列表里又变成空列）
     *
     * @param value 客户端上报的 code
     * @return 合法的 code
     */
    public static String normalize(String value) {
        TerminalType type = of(value);
        return type == null ? UNKNOWN.getValue() : type.getValue();
    }

    /**
     * 解析列表筛选条件
     * <p>
     * 前端两个下拉共用一个查询参数：传细类 code（{@code WEB_PC}）只筛这一种，
     * 传大类 code（{@code WEB}）展开成该大类下的全部细类。
     *
     * @param raw 细类或大类 code
     * @return 细类 code 列表；<b>空列表表示无法解析</b>，调用方应短路成「无匹配」而不是「不过滤」
     */
    public static List<String> resolveFilter(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        TerminalType type = of(raw);
        if (type != null) {
            return List.of(type.getValue());
        }
        TerminalCategory category = TerminalCategory.ofName(raw);
        if (category != null) {
            return codesOf(category);
        }
        // 非法值返回空：调用方必须短路成「无匹配」，不能退化成「不过滤」
        return List.of();
    }

    /**
     * 展示名，非法/为空时返回「未知」
     *
     * @param value code
     * @return 展示名
     */
    public static String labelOf(String value) {
        TerminalType type = of(value);
        return type == null ? UNKNOWN.getLabel() : type.getLabel();
    }
}

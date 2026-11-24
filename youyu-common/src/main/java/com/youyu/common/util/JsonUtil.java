package com.youyu.common.util;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.List;
import java.util.Map;

import com.alibaba.fastjson2.*;
import com.alibaba.fastjson2.filter.Filter;
import com.alibaba.fastjson2.writer.ObjectWriterProvider;

/**
 * 基于 FastJSON2 的 JSON 工具类
 * 
 * 集中管理 JSON 处理逻辑，便于未来如果 FastJSON2 出现严重 bug 时快速替换
 *
 * <p><b>安全约定（反序列化漏洞封堵）</b>：fastjson2 的 {@code autoType}（即 JSON 里的
 * {@code @type} 字段指定任意类并实例化）是 Java 里危害最大的反序列化攻击面。
 * 本工具类在静态初始化块中把 autoType 白名单收窄到 {@code com.youyu.**}，
 * 业务一律通过 {@link #fromJson(String, Class)} / {@link #fromJson(String, TypeReference)}
 * 等<b>显式类型</b>方法反序列化；严禁使用裸 {@code JSON.parseObject(json, Object.class)}
 * 或手动开启 {@code SupportAutoType} 去反序列化不可信输入。
 *
 * <p><b>格式约定（与 Jackson 3 逐字节对齐）</b>：项目里 HTTP 响应、MQ 消息都走 Jackson 3，
 * 本类作为协议层/安全层的序列化实现，输出格式必须与之完全一致，否则同一条数据经不同通道
 * 流转会出现格式漂移（签名、摘要、加密场景尤其致命，且不会报错）。因此静态块注册了三个
 * 时间类型的 {@code ObjectWriter}，把 FastJSON2 的默认写法改造成 Jackson 的 ISO-8601 写法：
 * <table border="1">
 * <caption>对齐前后对比</caption>
 * <tr><th>类型</th><th>FastJSON2 默认</th><th>对齐后（= Jackson 3）</th></tr>
 * <tr><td>{@code LocalDateTime}</td><td>2026-07-28 10:30:00</td><td>2026-07-28T10:30:00</td></tr>
 * <tr><td>{@code Date}</td><td>2026-07-28 10:00:00（JVM 时区墙钟）</td><td>2026-07-28T02:00:00.000Z（UTC）</td></tr>
 * <tr><td>{@code ZonedDateTime}</td><td>2026-07-28T10:00:00[Asia/Shanghai]</td><td>2026-07-28T10:00:00+08:00</td></tr>
 * </table>
 * {@code Instant}、{@code LocalDate}、{@code LocalTime}、{@code OffsetDateTime} 两边默认已一致，无需干预。
 *
 * @author demo
 */
public abstract class JsonUtil {

    /** autoType 白名单前缀：仅允许反序列化本项目自己的类 */
    private static final String AUTO_TYPE_ACCEPT_PREFIX = "com.youyu.";

    /**
     * {@code java.util.Date} 的输出格式：UTC + 固定 3 位毫秒 + {@code Z}，
     * 与 Jackson 3 对 {@code Date} 的默认输出（{@code 2026-07-28T02:00:00.000Z}）逐字节一致。
     */
    private static final DateTimeFormatter DATE_ISO_UTC =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSXXX").withZone(ZoneOffset.UTC);

    static {
        // 收窄 autoType 白名单：默认拒绝一切 @type 指定的类，仅放行 com.youyu 包下的类，
        // 从根上封死 fastjson2 利用 @type 实例化恶意类（如 JdbcRowSetImpl、TemplatesImpl 等）的 RCE 链。
        // 正常业务走显式类型反序列化，不依赖 autoType；此白名单只是"万一误开 autoType"时的兜底。
        // fastjson2 的 addAutoTypeAccept 支持包名前缀（以 . 结尾匹配子包）。
        JSONFactory.getDefaultObjectReaderProvider().addAutoTypeAccept(AUTO_TYPE_ACCEPT_PREFIX);
        registerIsoTimeWriters();
    }

    /**
     * 注册时间类型的 ISO-8601 写法，使本类的输出与 Jackson 3 完全一致。
     * <p>
     * 直接使用 {@code com.alibaba.fastjson2.JSON} 的代码不会触发本类加载，
     * 应显式调用一次本方法，避免同一进程内出现两种时间格式。
     */
    public static void registerIsoTimeWriters() {
        ObjectWriterProvider provider = JSONFactory.getDefaultObjectWriterProvider();

        // LocalDateTime：Jackson 固定输出秒位（10:30:00），而 LocalDateTime.toString() 在秒为 0 时
        // 会省略成 10:30，故必须走 Formatter，不能直接 toString()。
        provider.register(LocalDateTime.class, (out, object, fieldName, fieldType, features) ->
                out.writeString(DateTimeFormatter.ISO_LOCAL_DATE_TIME.format((LocalDateTime) object)));

        // Date：FastJSON2 默认按 JVM 时区输出无时区的墙钟串，与 Jackson 的 UTC 瞬时值相差一个时区，
        // 这是最容易静默出错的一种，必须显式转 UTC。
        provider.register(Date.class, (out, object, fieldName, fieldType, features) ->
                out.writeString(DATE_ISO_UTC.format(((Date) object).toInstant())));

        // ZonedDateTime：FastJSON2 默认带时区名 [Asia/Shanghai]，Jackson 输出偏移量 +08:00。
        provider.register(ZonedDateTime.class, (out, object, fieldName, fieldType, features) ->
                out.writeString(DateTimeFormatter.ISO_OFFSET_DATE_TIME.format((ZonedDateTime) object)));
    }

    /**
     * 将对象序列化为 JSON 字符串
     *
     * @param object 要序列化的对象
     * @return JSON 字符串，如果对象为 null 则返回 null
     */
    public static String toJson(Object object) {
        if (object == null) {
            return null;
        }
        return JSON.toJSONString(object);
    }

    /**
     * 将对象序列化为格式化的 JSON 字符串（带缩进）
     *
     * @param object 要序列化的对象
     * @return 格式化后的 JSON 字符串
     */
    public static String toPrettyJson(Object object) {
        if (object == null) {
            return null;
        }
        return JSON.toJSONString(object, JSONWriter.Feature.PrettyFormat);
    }

    /**
     * 将对象序列化为 JSON 字符串（支持自定义过滤器）
     * 过滤器可用于控制哪些字段被序列化，例如隐藏敏感信息
     *
     * @param object 要序列化的对象
     * @param filters 序列化过滤器（如 PropertyFilter、NameFilter、ValueFilter 等）
     * @return JSON 字符串
     * 
     * 使用示例：
     * <pre>{@code
     * // 隐藏密码字段
     * PropertyFilter filter = (obj, name, value) -> !"password".equals(name);
     * String json = JsonUtil.toJsonWithFilter(user, filter);
     * }</pre>
     */
    public static String toJsonWithFilter(Object object, Filter... filters) {
        if (object == null) {
            return null;
        }
        return JSON.toJSONString(object, filters);
    }

    /**
     * 将 JSON 字符串反序列化为指定类型
     *
     * @param json JSON 字符串
     * @param clazz 目标类型
     * @param <T> 泛型类型
     * @return 反序列化后的对象，如果 json 为 null 或空则返回 null
     */
    public static <T> T fromJson(String json, Class<T> clazz) {
        if (json == null || json.isEmpty()) {
            return null;
        }
        return JSON.parseObject(json, clazz);
    }

    /**
     * 将 JSON 字符串反序列化为指定泛型类型
     * 用于处理复杂的泛型类型，如 List<User>、Map<String, Object> 等
     *
     * @param json JSON 字符串
     * @param typeReference 包含泛型信息的类型引用
     * @param <T> 泛型类型
     * @return 反序列化后的对象
     * 
     * 使用示例：
     * <pre>{@code
     * List<User> users = JsonUtil.fromJson(jsonString, new TypeReference<List<User>>(){});
     * Map<String, Object> map = JsonUtil.fromJson(jsonString, new TypeReference<Map<String, Object>>(){});
     * }</pre>
     */
    public static <T> T fromJson(String json, TypeReference<T> typeReference) {
        if (json == null || json.isEmpty()) {
            return null;
        }
        return JSON.parseObject(json, typeReference);
    }



    /**
     * 将 JSON 字符串转换为 List
     *
     * @param json JSON 数组字符串
     * @param clazz 元素类型
     * @param <T> 元素泛型类型
     * @return 对象列表，如果 json 为 null 或空则返回空列表
     */
    public static <T> List<T> toList(String json, Class<T> clazz) {
        if (json == null || json.isEmpty()) {
            return List.of();
        }
        return JSON.parseArray(json, clazz);
    }



    /**
     * 将 JSON 字符串转换为 Map
     *
     * @param json JSON 对象字符串
     * @return Map 对象，如果 json 为 null 或空则返回空 Map
     */
    public static Map<String, Object> toMap(String json) {
        if (json == null || json.isEmpty()) {
            return Map.of();
        }
        return JSON.parseObject(json, new TypeReference<Map<String, Object>>() {});
    }

    /**
     * 将 JSON 字符串解析为 JSONObject
     *
     * @param json JSON 字符串
     * @return JSONObject 对象，如果 json 为 null 或空则返回 null
     */
    public static JSONObject parseObject(String json) {
        if (json == null || json.isEmpty()) {
            return null;
        }
        return JSON.parseObject(json);
    }

    /**
     * 将 JSON 字符串解析为 JSONArray
     *
     * @param json JSON 数组字符串
     * @return JSONArray 对象，如果 json 为 null 或空则返回 null
     */
    public static JSONArray parseArray(String json) {
        if (json == null || json.isEmpty()) {
            return null;
        }
        return JSON.parseArray(json);
    }

    /**
     * 检查字符串是否为合法的 JSON 格式
     *
     * @param json 待检查的字符串
     * @return true 表示是合法 JSON，false 表示不是
     */
    public static boolean isValidJson(String json) {
        if (json == null || json.isEmpty()) {
            return false;
        }
        try {
            JSON.parse(json);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 将对象转换为 JSONObject
     *
     * @param object 源对象
     * @return JSONObject 对象
     */
    public static JSONObject toJsonObject(Object object) {
        if (object == null) {
            return null;
        }
        if (object instanceof JSONObject) {
            return (JSONObject) object;
        }
        return JSON.parseObject(toJson(object));
    }

    /**
     * 通过 JSON 序列化/反序列化实现对象的深拷贝
     *
     * @param object 要克隆的对象
     * @param clazz 目标类型
     * @param <T> 泛型类型
     * @return 克隆后的对象
     */
    public static <T> T deepClone(T object, Class<T> clazz) {
        if (object == null) {
            return null;
        }
        String json = toJson(object);
        return fromJson(json, clazz);
    }

    /**
     * 获取 JSON 字符串的字节数组（UTF-8 编码）
     *
     * @param object 要序列化的对象
     * @return UTF-8 编码的字节数组
     */
    public static byte[] toJsonBytes(Object object) {
        if (object == null) {
            return null;
        }
        return JSON.toJSONBytes(object);
    }

    /**
     * 将 JSON 字节数组反序列化为对象
     *
     * @param bytes JSON 字节数组
     * @param clazz 目标类型
     * @param <T> 泛型类型
     * @return 反序列化后的对象
     */
    public static <T> T fromJsonBytes(byte[] bytes, Class<T> clazz) {
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        return JSON.parseObject(bytes, clazz);
    }

    /**
     * 合并多个对象为一个 JSON 对象
     * 后面的对象会覆盖前面对象中相同的键
     *
     * @param objects 要合并的对象数组
     * @return 合并后的 JSON 字符串
     */
    public static String merge(Object... objects) {
        if (objects == null || objects.length == 0) {
            return "{}";
        }
        
        JSONObject merged = new JSONObject();
        for (Object obj : objects) {
            if (obj != null) {
                JSONObject json = toJsonObject(obj);
                if (json != null) {
                    merged.putAll(json);
                }
            }
        }
        return merged.toJSONString();
    }
}

package com.youyu.framework.export.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 导出注解，标注在 Controller 导出方法上。
 * <p>
 * 生效方式：前端使用与业务查询同一接口，并带上 {@code export=1}（可选 {@code async=1}）参数。
 * <ul>
 *   <li>不带 export 参数：走正常业务查询，返回 JSON</li>
 *   <li>export=1 且同步：ResponseBodyAdvice 拦截 Result，数据流式写入响应（下载文件）</li>
 *   <li>export=1 且 async=1：立即返回下载任务ID，后台异步生成文件，经 {@code ExportFileStore}
 *       上传文件服务并写入下载中心，用户通过下载中心自助下载</li>
 * </ul>
 * <p>
 * 使用示例：
 * <pre>{@code
 * @GetMapping("/list")
 * @Export(i18nPrefix = "export.accountChange.", value = "addTime,tradeTypeLabel,beforeAmount,tradeAmount,totalAmount",
 *         filename = "accountChange", type = "order")
 * public Result<Page<AccountChangeLogVO>> accountLogList(ProxyRequest q, MerchantAccountQuery query) {
 *     ...
 * }
 * }</pre>
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Export {

    /**
     * 表头国际化前缀。
     * <p>
     * 每个字段的表头文案通过 {@code I18N.msg(i18nPrefix + fieldName, locale)} 生成。
     * 例如 i18nPrefix="export.accountChange."，字段 "addTime" 对应 key "export.accountChange.addTime"。
     */
    String i18nPrefix() default "";

    /**
     * 逗号分隔的字段列表，决定导出的列及其顺序。
     * <p>
     * 从返回数据对象的 getter 属性中按该顺序导出。
     */
    String value();

    /**
     * 导出文件名（不含扩展名），扩展名由 {@link #format()} 决定。
     */
    String filename() default "export";

    /**
     * 导出文件格式，默认 CSV。
     */
    ExportFormat format() default ExportFormat.CSV;

    /**
     * 是否异步导出。
     * <p>
     * 异步=true 时接口立即返回下载任务ID，文件在后台线程分批生成，生成后经
     * {@code ExportFileStore} 上传（OSS/本地）并写入下载中心，用户通过下载中心自助下载。
     * 异步导出要求业务登记 {@code ExportDataProvider}（框架代管分批取数）。
     */
    boolean async() default false;

    /**
     * 导出行数上限（覆盖全局 {@code youyu.export.max-rows}）。
     * <p>
     * 值 &lt;= 0 时使用全局配置。仅在业务登记了 {@code ExportDataProvider} 时生效，
     * 用于 count(*) 后判定是否超限（超限直接报错）。
     */
    long maxRows() default -1L;

    /**
     * CSV 是否带 BOM（防止 Excel 打开中文乱码），默认 true。
     */
    boolean withBom() default true;

    /**
     * 导出文件编码，默认 UTF-8。
     */
    String charset() default "UTF-8";

    /**
     * 主类型（领域，必填），写入下载记录的 {@code type}，用于区分来源，如 user / order / product。
     */
    String type() default "";

    /**
     * 次类型（可空），写入下载记录的 {@code sub_type}，用于细分来源，如 user_export / user_import。
     */
    String subType() default "";
}

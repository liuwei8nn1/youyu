package com.youyu.framework.security.encrypt.field.batch;

import lombok.Data;

/**
 * 字段加密跑批任务
 * <p>
 * 通过 JSON 配置（见使用文档），支持三种模式：
 * <ul>
 *   <li>{@link Mode#SCAN}：只统计表字段中明文 / 密文数量，不改数据；</li>
 *   <li>{@link Mode#ENCRYPT}：把明文加密后写回；</li>
 *   <li>{@link Mode#DECRYPT}：把密文解密后写回（回滚 / 迁移密钥时使用）。</li>
 * </ul>
 * 默认 {@code dryRun=true}，只试算不落库；确认无误后显式改成 false。
 */
@Data
public class CryptoBatchTask {

    public enum Mode {
        SCAN, ENCRYPT, DECRYPT
    }

    /** 执行模式 */
    private Mode mode = Mode.SCAN;

    /** 表名，仅允许字母、数字、下划线 */
    private String table;

    /** 需要处理的列名，仅允许字母、数字、下划线 */
    private String column;

    /** 主键列名，默认 id */
    private String idColumn = "id";

    /** 密钥派生上下文，必须与 DO 注解上的 context 完全一致 */
    private String context;

    /** 是否确定性加密，必须与 DO 注解一致 */
    private boolean deterministic = false;

    /** 每批处理行数 */
    private int batchSize = 500;

    /** 是否只试算不落库，默认 true */
    private boolean dryRun = true;
}

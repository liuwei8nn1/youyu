package com.youyu.framework.security.encrypt.field.batch;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 字段加密跑批结果
 */
@Data
public class CryptoBatchResult {

    private CryptoBatchTask.Mode mode;

    private String table;

    private String column;

    private boolean dryRun;

    /** 候选行数（SCAN 模式下为总行数） */
    private long total;

    /** 成功处理行数（SCAN 模式下为已加密行数） */
    private long processed;

    /** 跳过行数（SCAN 模式下为空值行数） */
    private long skipped;

    /** 失败行数 */
    private long failed;

    /** 抽样结果（最多保留 10 条，避免日志爆量） */
    private List<String> samples = new ArrayList<>();

    /** 错误信息（最多保留 20 条） */
    private List<String> errors = new ArrayList<>();

    public void addSample(String sample) {
        if (samples.size() < 10) {
            samples.add(sample);
        }
    }

    public void addError(String error) {
        if (errors.size() < 20) {
            errors.add(error);
        }
    }
}

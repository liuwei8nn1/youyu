package com.youyu.user.application.dto;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 员工批量导入结果
 * <p>
 * 逐行独立事务：成功多少条就是多少条，失败行只回滚自己，
 * 前端按 {@code failures} 回显「第几行、哪个用户名、为什么失败」。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ImportEmployeesResult {

    /** 提交总行数 */
    private int total;
    /** 成功条数 */
    private int successCount;
    /** 失败条数 */
    private int failedCount;
    /** 失败明细 */
    private List<RowFailure> failures;

    /**
     * 单行失败明细
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RowFailure {
        /** 行号（按 Excel 口径，表头算第 1 行，数据从第 2 行开始） */
        private int row;
        /** 该行填写的用户名，便于人工核对 */
        private String username;
        /** 失败原因 */
        private String reason;
    }
}

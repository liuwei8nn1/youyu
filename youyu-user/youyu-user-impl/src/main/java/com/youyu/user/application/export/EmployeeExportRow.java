package com.youyu.user.application.export;

import lombok.Data;

/**
 * 员工导出行。
 * <p>
 * 与 {@code EmployeeVO} 分开：导出面向人读，部门/岗位要落名称而非 ID，
 * 时间要落格式化字符串而非 ISO 带 T 的字面量。
 */
@Data
public class EmployeeExportRow {

    private String username;

    private String phone;

    private String email;

    private String deptName;

    private String postName;

    private String statusLabel;

    /** 入职时间，{@code yyyy-MM-dd HH:mm:ss} */
    private String hireDate;

    /** 创建时间，{@code yyyy-MM-dd HH:mm:ss} */
    private String createTime;
}

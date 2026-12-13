package com.youyu.user.application.service;

import com.youyu.common.i18n.I18N;
import com.youyu.user.api.constant.UserI18nKey;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.youyu.basics.api.operlog.dto.OperLogMessage;
import com.youyu.basics.sdk.operlog.OperLogParams;
import com.youyu.basics.sdk.operlog.OperLogPublisher;
import com.youyu.user.application.dto.CreateEmployeeRequest;
import com.youyu.user.application.dto.ImportEmployeesResult;
import com.youyu.user.application.dto.ImportEmployeesResult.RowFailure;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import jakarta.annotation.Resource;

/**
 * 员工批量导入
 * <p>
 * <b>为什么不做「整批一个事务」</b>：导入是「能进多少进多少」的场景，
 * 一行手机号重复就把 199 条正常数据一起回滚，用户还得自己找是哪一行。
 * 这里逐行调用 {@link EmployeeApplicationService#createEmployee}，
 * 每次调用走的是它自己的 {@code @Transactional}（REQUIRED，另一个 Bean → 代理生效），
 * 天然就是「一行一个事务、失败只回滚自己」，不需要额外的 REQUIRES_NEW。
 * <p>
 * 代价是部分成功：所以返回体必须给出逐行失败原因，前端原样回显。
 */
@Slf4j
@Service
public class EmployeeImportService {

    @Resource
    private EmployeeApplicationService employeeApplicationService;
    @Resource
    private OperLogPublisher operLogPublisher;
    /** 单次导入行数上限：防止一次请求把整库连接占满（前端也会按这个值分批） */
    @Value("${user.employee.import.max-rows:200}")
    private int maxRows;

    /**
     * 批量导入
     *
     * @param rows 行数据（已由前端解析并做基础格式校验）
     */
    public ImportEmployeesResult importEmployees(List<CreateEmployeeRequest> rows) {
        if (rows == null || rows.isEmpty()) {
            throw new IllegalArgumentException(I18N.msg(UserI18nKey.EMPLOYEE_IMPORT_EMPTY));
        }
        if (maxRows > 0 && rows.size() > maxRows) {
            throw new IllegalArgumentException(I18N.msg(UserI18nKey.EMPLOYEE_IMPORT_TOO_MANY, maxRows));
        }

        List<RowFailure> failures = new ArrayList<>();
        int successCount = 0;
        for (int i = 0; i < rows.size(); i++) {
            CreateEmployeeRequest row = rows.get(i);
            // 行号按 Excel 习惯：第 1 行是表头，数据从第 2 行开始
            int rowNo = i + 2;
            try {
                if (row == null) {
                    throw new IllegalArgumentException(I18N.msg(UserI18nKey.EMPLOYEE_IMPORT_BLANK_ROW));
                }
                // 嵌套 List 里的元素不会被 @Valid 级联校验，必须显式调用
                row.validate();
                employeeApplicationService.createEmployee(row);
                successCount++;
            } catch (RuntimeException e) {
                failures.add(new RowFailure(rowNo, row != null ? row.getUsername() : null, rootMessage(e)));
            }
        }

        ImportEmployeesResult result = ImportEmployeesResult.builder()
                .total(rows.size())
                .successCount(successCount)
                .failedCount(failures.size())
                .failures(failures)
                .build();

        operLogPublisher.publish(OperLogMessage.builder()
                .module("user")
                .operation("批量导入员工")
                .params(OperLogParams.of(Map.of(
                        "total", result.getTotal(),
                        "successCount", result.getSuccessCount(),
                        "failedCount", result.getFailedCount())))
                .build());

        log.info("员工批量导入完成，total: {}, success: {}, failed: {}",
                result.getTotal(), result.getSuccessCount(), result.getFailedCount());
        return result;
    }

    /**
     * 取最内层异常信息：Feign / 事务包装层的 message 往往是「xxx failed」这种废话
     */
    private String rootMessage(Throwable e) {
        Throwable current = e;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        String message = current.getMessage();
        return message == null || message.isBlank() ? current.getClass().getSimpleName() : message;
    }
}

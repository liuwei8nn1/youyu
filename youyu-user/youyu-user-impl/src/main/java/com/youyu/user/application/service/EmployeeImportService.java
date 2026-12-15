package com.youyu.user.application.service;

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
import com.youyu.common.exception.ClientFaultException;
import com.youyu.common.exception.YouyuException;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.i18n.I18N;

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
        AssertParam.assertTrue(rows != null && !rows.isEmpty(), UserI18nKey.EMPLOYEE_IMPORT_EMPTY);
        if (maxRows > 0 && rows.size() > maxRows) {
            throw ClientFaultException.of(UserI18nKey.EMPLOYEE_IMPORT_TOO_MANY,  maxRows);
        }

        List<RowFailure> failures = new ArrayList<>();
        int successCount = 0;
        for (int i = 0; i < rows.size(); i++) {
            CreateEmployeeRequest row = rows.get(i);
            // 行号按 Excel 习惯：第 1 行是表头，数据从第 2 行开始
            int rowNo = i + 2;
            try {
                AssertParam.assertNotNull(row, UserI18nKey.EMPLOYEE_IMPORT_BLANK_ROW);
                // 嵌套 List 里的元素不会被 @Valid 级联校验，必须显式调用
                row.validate();
                employeeApplicationService.createEmployee(row);
                successCount++;
            } catch (RuntimeException e) {
                YouyuException youyu = findYouyuException(e);
                if (youyu == null) {
                    log.error("员工导入第 {} 行失败", rowNo, e);
                }
                failures.add(new RowFailure(rowNo, row != null ? row.getUsername() : null, failureReason(youyu)));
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
     * 失败原因文案。
     * <p>
     * 业务 / 参数异常（{@link YouyuException}）只带 i18n key，这里翻译成当前 Locale 文案回显；
     * 技术异常不把原文 / 堆栈回给前端，统一给「导入失败」通用文案，技术细节已进日志。
     */
    private String failureReason(YouyuException youyu) {
        if (youyu == null) {
            return I18N.msg(UserI18nKey.EMPLOYEE_IMPORT_ROW_FAILED);
        }
        Object[] args = youyu.args();
        return I18N.msg(youyu.msgKey(), args != null ? args : new Object[0]);
    }

    /**
     * 沿 cause 链找最内层的 {@link YouyuException}：Feign / 事务代理常会把业务异常再包一层，
     * 直接 {@code instanceof} 会把「用户名已存在」误判成技术故障。找不到返回 null。
     */
    private YouyuException findYouyuException(Throwable e) {
        Throwable current = e;
        while (current != null) {
            if (current instanceof YouyuException youyu) {
                return youyu;
            }
            Throwable cause = current.getCause();
            if (cause == current) {
                break;
            }
            current = cause;
        }
        return null;
    }
}

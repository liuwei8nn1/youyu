package com.youyu.basics.application.operlog.export;

import com.youyu.basics.domain.operlog.model.OperLog;
import com.youyu.basics.domain.operlog.query.OperLogQuery;
import com.youyu.basics.domain.operlog.repository.OperLogRepository;
import com.youyu.common.i18n.I18N;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.framework.export.provider.ExportDataProvider;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;

/**
 * 操作日志导出数据源。
 * <p>
 * 按 OFFSET 分批取数，商户边界由租户插件保证：
 * 商户员工导出的只会是本商户日志。审计日志可能较多，导出走框架的行数上限保护。
 */
public class OperLogExportProvider implements ExportDataProvider<OperLogExportRow> {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final OperLogQuery query;
    private final OperLogRepository operLogRepository;

    public OperLogExportProvider(OperLogQuery query, OperLogRepository operLogRepository) {
        this.query = query;
        this.operLogRepository = operLogRepository;
    }

    @Override
    public long count() {
        return operLogRepository.count(query);
    }

    @Override
    public Page<OperLogExportRow> fetchNextBatch(long pageNum, int pageSize, OperLogExportRow lastRow) {
        Page<OperLog> logPage = operLogRepository.pageQuery(new Page<>(pageNum, pageSize), query);

        List<OperLogExportRow> rows = logPage.getRecords().stream().map(this::toRow).toList();
        return new Page<OperLogExportRow>(logPage.getCurrent(), logPage.getSize(), logPage.getTotal())
                .setList(rows);
    }

    private OperLogExportRow toRow(OperLog log) {
        OperLogExportRow row = new OperLogExportRow();
        row.setOperTime(formatTime(log.getOperTime()));
        row.setOperatorName(nullToEmpty(log.getOperatorName()));
        row.setOperatorTypeLabel(operatorTypeLabel(log.getOperatorType()));
        row.setModule(nullToEmpty(log.getModule()));
        row.setOperation(nullToEmpty(log.getOperation()));
        row.setRequestMethod(nullToEmpty(log.getRequestMethod()));
        row.setRequestUri(nullToEmpty(log.getRequestUri()));
        row.setIp(nullToEmpty(log.getIp()));
        row.setStatusLabel(Objects.equals(log.getStatus(), 1)
                ? I18N.msgOrDefault("operlog.status.success", "成功")
                : I18N.msgOrDefault("operlog.status.fail", "失败"));
        row.setCostTime(log.getCostTime() == null ? "" : String.valueOf(log.getCostTime()));
        row.setErrorMsg(nullToEmpty(log.getErrorMsg()));
        return row;
    }

    private String operatorTypeLabel(Integer operatorType) {
        if (operatorType == null) {
            return I18N.msgOrDefault("operlog.operator.unknown", "未知");
        }
        return switch (operatorType) {
            case 1 -> I18N.msgOrDefault("operlog.operator.customer", "顾客");
            case 2 -> I18N.msgOrDefault("operlog.operator.staff", "员工");
            default -> I18N.msgOrDefault("operlog.operator.unknown", "未知");
        };
    }

    private String formatTime(LocalDateTime time) {
        return time == null ? "" : DATE_TIME.format(time);
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}

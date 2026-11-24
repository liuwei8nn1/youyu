package com.youyu.user.application.export;

import com.youyu.common.i18n.I18N;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.framework.export.provider.ExportDataProvider;
import com.youyu.user.domain.model.Dept;
import com.youyu.user.domain.model.Employee;
import com.youyu.user.domain.model.Post;
import com.youyu.user.domain.repository.EmployeeRepository;
import com.youyu.user.infrastructure.persistence.entity.EmployeeDO;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 员工导出数据源。
 * <p>
 * 按 {@link com.youyu.framework.export.provider.ExportFetchMode#OFFSET} 分批取数；
 * 部门/岗位名称在构造时一次性加载（一个商户的组织规模有限），避免逐行查库。
 * 取数走 {@link EmployeeRepository#listPage}，商户边界由仓储层保证，
 * 因此商户管理员导出的只会是本商户员工。
 */
public class EmployeeExportProvider implements ExportDataProvider<EmployeeExportRow> {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final String keyword;
    private final Long deptId;
    private final Long postId;
    private final Integer status;
    private final EmployeeRepository employeeRepository;
    private final Map<Long, String> deptNameMap;
    private final Map<Long, String> postNameMap;

    public EmployeeExportProvider(String keyword, Long deptId, Long postId, Integer status,
                                  EmployeeRepository employeeRepository,
                                  List<Dept> depts, List<Post> posts) {
        this.keyword = keyword;
        this.deptId = deptId;
        this.postId = postId;
        this.status = status;
        this.employeeRepository = employeeRepository;
        this.deptNameMap = new HashMap<>();
        for (Dept dept : depts) {
            deptNameMap.put(dept.getId(), dept.getDeptName());
        }
        this.postNameMap = new HashMap<>();
        for (Post post : posts) {
            postNameMap.put(post.getId(), post.getPostName());
        }
    }

    @Override
    public long count() {
        return employeeRepository.count(keyword, deptId, postId, status);
    }

    @Override
    public Page<EmployeeExportRow> fetchNextBatch(long pageNum, int pageSize, EmployeeExportRow lastRow) {
        com.baomidou.mybatisplus.extension.plugins.pagination.Page<EmployeeDO> queryPage =
                new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(pageNum, pageSize);
        com.baomidou.mybatisplus.extension.plugins.pagination.Page<Employee> employeePage =
                employeeRepository.listPage(queryPage, keyword, deptId, postId, status);

        List<EmployeeExportRow> rows = employeePage.getRecords().stream()
                .map(this::toRow)
                .toList();

        Page<EmployeeExportRow> result =
                new Page<>(employeePage.getCurrent(), employeePage.getSize(), employeePage.getTotal());
        result.setRecords(rows);
        return result;
    }

    private EmployeeExportRow toRow(Employee employee) {
        EmployeeExportRow row = new EmployeeExportRow();
        row.setUsername(employee.getUsername());
        row.setPhone(nullToEmpty(employee.getPhone()));
        row.setEmail(nullToEmpty(employee.getEmail()));
        row.setDeptName(deptNameMap.getOrDefault(employee.getDeptId(), ""));
        row.setPostName(postNameMap.getOrDefault(employee.getPostId(), ""));
        row.setStatusLabel(statusLabel(employee.getStatus()));
        row.setHireDate(formatTime(employee.getHireDate()));
        row.setCreateTime(formatTime(employee.getCreateTime()));
        return row;
    }

    private String statusLabel(Integer status) {
        if (Objects.equals(status, 1)) {
            return I18N.msg("employee.status.enabled", "启用");
        }
        return I18N.msg("employee.status.disabled", "禁用");
    }

    private String formatTime(LocalDateTime time) {
        return time == null ? "" : DATE_TIME.format(time);
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}

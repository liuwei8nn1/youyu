package com.youyu.basics.domain.file.query;

import com.youyu.framework.datasource.mybatis.Page;
import lombok.Data;

/**
 * 下载中心记录查询对象（领域层，供仓储分页查询）
 */
@Data
public class DownloadRecordQuery {

    /** 用户ID（可为空） */
    private Long userId;

    /** 主类型（可为空） */
    private String type;

    /** 次类型（可为空） */
    private String subType;

    /** 分页参数 */
    private Page<?> page;
}

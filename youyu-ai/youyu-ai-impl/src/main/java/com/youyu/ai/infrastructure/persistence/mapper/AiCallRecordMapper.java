package com.youyu.ai.infrastructure.persistence.mapper;

import com.youyu.ai.infrastructure.persistence.entity.AiCallRecordDO;
import com.youyu.framework.datasource.mybatis.BaseDao;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * AI 调用记录 Mapper。
 */
@Mapper
public interface AiCallRecordMapper extends BaseDao<AiCallRecordDO> {

    /**
     * 流式结算：RUNNING → 终态，回填 token / 成本 / 耗时 / 实际提供商与模型 / 错误码 / 响应正文。
     * <p>
     * 降级成功时实际提供商与开流前记录的主提供商不同，这两列必须一起更新，
     * 否则成本（按实际单价算）与提供商（记的是主提供商）会互相矛盾。
     * <p>
     * 必须带 {@code status = RUNNING} 条件：结算之后若再进异常分支（如助手消息落库失败），
     * 第二次结算只会影响 0 行，不会把已写好的 SUCCESS 覆盖成 PARTIAL。
     */
    @Update("""
            UPDATE """ + AiCallRecordDO.TABLE + """
            SET status = #{status},
                prompt_tokens = #{promptTokens},
                completion_tokens = #{completionTokens},
                total_tokens = #{totalTokens},
                cost_micros = #{costMicros},
                processing_time_ms = #{processingTimeMs},
                provider_code = #{providerCode},
                model = #{model},
                error_code = #{errorCode},
                response_content = #{responseContent}
            WHERE request_id = #{requestId}
              AND status = #{runningStatus}
            """)
    int settle(@Param("requestId") String requestId,
               @Param("runningStatus") int runningStatus,
               @Param("status") int status,
               @Param("promptTokens") int promptTokens,
               @Param("completionTokens") int completionTokens,
               @Param("totalTokens") int totalTokens,
               @Param("costMicros") long costMicros,
               @Param("processingTimeMs") long processingTimeMs,
               @Param("providerCode") String providerCode,
               @Param("model") String model,
               @Param("errorCode") String errorCode,
               @Param("responseContent") String responseContent);

    /**
     * 收尾孤儿：RUNNING 且创建时间早于 now - 阈值 → FAIL(STREAM_ABANDONED)。
     * <p>
     * 阈值单位必须是秒：MySQL 没有「毫秒」的 INTERVAL 单位，写成 MICROSECOND 再传毫秒会小 1000 倍，
     * 正常的长回答（超过阈值/1000 秒）会被误判成孤儿记成失败。
     */
    @Update("""
            UPDATE """ + AiCallRecordDO.TABLE + """
            SET status = #{terminalStatus}, error_code = #{errorCode}
            WHERE status = #{runningStatus}
              AND create_time < DATE_SUB(NOW(), INTERVAL #{olderThanSeconds} SECOND)
            """)
    int failStaleRunning(@Param("runningStatus") int runningStatus,
                         @Param("terminalStatus") int terminalStatus,
                         @Param("errorCode") String errorCode,
                         @Param("olderThanSeconds") long olderThanSeconds);

    /**
     * 列出孤儿记录的 request_id（阈值口径与 {@link #failStaleRunning} 一致）。
     * 收尾账本前先取，供调用方连带释放对应的图执行检查点。
     */
    @Select("""
            SELECT request_id FROM """ + AiCallRecordDO.TABLE + """
            WHERE status = #{runningStatus}
              AND create_time < DATE_SUB(NOW(), INTERVAL #{olderThanSeconds} SECOND)
              AND request_id IS NOT NULL
              AND request_id <> ''
            """)
    List<String> listStaleRunningRequestIds(@Param("runningStatus") int runningStatus,
                                            @Param("olderThanSeconds") long olderThanSeconds);

    /** 抹掉指定调用的对话正文（删会话时用），统计所需的元数据保留 */
    @Update("""
            <script>
            UPDATE """ + AiCallRecordDO.TABLE + """
            SET request_content = NULL, response_content = NULL
            WHERE request_id IN
            <foreach collection="requestIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    int clearContent(@Param("requestIds") java.util.List<String> requestIds);
}

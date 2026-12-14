package com.youyu.ai.domain.repository;

import com.youyu.ai.domain.model.AiCallRecord;
import com.youyu.ai.domain.model.CallSettlement;

/**
 * AI 调用账本仓储端口。
 */
public interface AiCallRecordRepository {

    /**
     * 追加一条调用记录。
     * <p>
     * 记账失败不允许影响用户请求：调用方负责吞掉异常并记日志。
     */
    void save(AiCallRecord record);

    /**
     * 结算流式调用记录：把 RUNNING 更新为 SUCCESS / PARTIAL / FAIL，并回填 token、成本、耗时、
     * 实际提供商与模型、错误码。按 request_id 更新，避免并发下串记录。
     * <p>
     * 只结算处于 RUNNING 的记录：重复结算（结算后再抛异常的兜底分支）不会覆盖已写入的终态。
     */
    void settle(String requestId, CallSettlement settlement);

    /**
     * 把卡在 RUNNING 超过阈值的孤儿记录收尾为 FAIL（进程被杀、没有写终态）。
     *
     * @param olderThanMs 只处理创建时间早于「现在 - 该毫秒数」的记录
     * @return 收尾条数
     */
    int failStaleRunning(long olderThanMs);

    /**
     * 列出卡在 RUNNING 超过阈值的孤儿记录的 request_id（收尾前先取，便于连带清理执行现场）。
     *
     * @param olderThanMs 只处理创建时间早于「现在 - 该毫秒数」的记录
     */
    java.util.List<String> listStaleRunningRequestIds(long olderThanMs);

    /**
     * 清掉指定调用的对话正文（删会话时用）。
     * <p>
     * 账本只保留统计所需的非对话元数据；正文只在「调用日志正文」开关打开时才存在，
     * 用户删会话时必须一并抹掉，否则隐私内容会以账本为残留。
     *
     * @param requestIds 要清理的调用标识
     * @return 受影响条数
     */
    int clearContent(java.util.List<String> requestIds);
}

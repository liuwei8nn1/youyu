package com.youyu.ai.domain.repository;

import java.util.List;
import java.util.Map;

/**
 * 评测预检只读快照端口：账本水位、轮次快照、模型/路由/扩展指纹。
 * <p>
 * 把跨表只读查询收敛在基础设施实现里，评测编排本身不直接写 SQL；
 * 后续生产抽样评估若接入别的事实表，也只需要扩展这一端口。
 */
public interface KnowledgeEvaluationSnapshotRepository {

    /** 本次运行开始前的调用账本水位，用于按 id 增量统计成本与调用次数。 */
    long maxCallRecordId();

    /** 水位之后的评测身份调用汇总：calls / prompt_tokens / completion_tokens / cost_micros。 */
    Map<String, Object> runLedger(long startId, long userId);

    /** 读取轮次落库快照（规划、检索候选与入选切片、降级与耗时）。 */
    Map<String, Object> findTurn(Long turnId);

    /** 读取某轮关联的全部调用账本（按 id 升序）。 */
    List<Map<String, Object>> listCallRecordsByTurn(Long turnId);

    /** 模型与提供商配置指纹快照（用于判断基线与本次配置是否变化）。 */
    List<Map<String, Object>> listModels();

    /** 场景路由配置快照。 */
    List<Map<String, Object>> listRoutes();

    /** 数据库检索扩展版本快照（vector / pg_search）。 */
    List<Map<String, Object>> listExtensions();
}
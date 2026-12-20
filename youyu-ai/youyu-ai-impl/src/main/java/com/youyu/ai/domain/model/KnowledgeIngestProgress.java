package com.youyu.ai.domain.model;

/**
 * 资料处理进度回调：适配器在每批 embedding 前后回调，应用层负责查状态与落库进度。
 * <p>
 * 用于「页面手动停止」：停止接口把状态从 PROCESSING 改走之后，worker 在下一批开始前发现状态变化即中止，
 * 不写切片；已经发出的单批请求无法中途打断，最多多消耗一批 token。
 */
public interface KnowledgeIngestProgress {

    /**
     * 一批 embedding 开始前调用；返回 false 表示资料已不在处理中（被停止 / 删除），应中止。
     */
    boolean beforeBatch(int processedChunks, int totalChunks);

    /**
     * 一批 embedding 完成后调用（已含本批）；失败 / 中止不回调。
     */
    void afterBatch(int processedChunks, int totalChunks);
}

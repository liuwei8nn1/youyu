package com.youyu.ai.interfaces.vo;

import lombok.Data;

import java.util.List;

/**
 * 用户端入口引导：可用性由后端下发，前端不硬编码。
 */
@Data
public class BootstrapVO {

    /** AI 入口是否可用（未配置 / provider 全挂时为 false） */
    private boolean available;

    /** 会话轮数上限 */
    private int turnLimit;

    /** 预置问题（首版给通用引导，阶段 B 后可按商品类目定制） */
    private List<String> presetQuestions;

    /** 可选模型列表（仅启用的模型且其提供商可用）；h5 指定模型时把 id 作为 modelId 传回 */
    private List<ModelOptionVO> models;
}

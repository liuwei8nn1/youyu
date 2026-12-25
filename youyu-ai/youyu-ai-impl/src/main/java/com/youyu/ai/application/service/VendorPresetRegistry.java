package com.youyu.ai.application.service;

import com.youyu.ai.api.constant.AiVendor;
import com.youyu.ai.interfaces.vo.VendorPresetModelVO;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 厂商预置模型目录（运营数据，不进 api 契约层）。
 * <p>
 * 只用于「新增厂商时快捷勾选」：创建出来的模型行仍是普通记录，后续可单独编辑或删除。
 * 预置单价按 0 给出，由管理员按实际计费填写；上下文窗口为常见值，可改。
 */
@Component
public class VendorPresetRegistry {

    private static final Map<AiVendor, List<VendorPresetModelVO>> PRESETS = new LinkedHashMap<>();

    static {
        PRESETS.put(AiVendor.DASHSCOPE, List.of(
                preset("qwen-plus", "通义千问 Plus", 131_072),
                preset("qwen-max", "通义千问 Max", 32_768),
                preset("qwen-turbo", "通义千问 Turbo", 1_000_000),
                preset("deepseek-v3", "DeepSeek V3（百炼）", 65_536)));

        PRESETS.put(AiVendor.DEEPSEEK, List.of(
                preset("deepseek-chat", "DeepSeek Chat", 65_536),
                preset("deepseek-reasoner", "DeepSeek Reasoner", 65_536)));

        PRESETS.put(AiVendor.SILICONFLOW, List.of(
                preset("deepseek-ai/DeepSeek-V3", "DeepSeek V3（硅基流动）", 65_536),
                preset("Qwen/Qwen2.5-72B-Instruct", "Qwen2.5 72B（硅基流动）", 32_768)));

        PRESETS.put(AiVendor.OPENAI, List.of(
                preset("gpt-4o-mini", "GPT-4o mini", 128_000),
                preset("gpt-4o", "GPT-4o", 128_000)));

        PRESETS.put(AiVendor.CUSTOM, List.of());
    }

    /** 某厂商的预置模型清单（未知厂商返回空列表） */
    public List<VendorPresetModelVO> presetsOf(String vendorCode) {
        return new ArrayList<>(PRESETS.getOrDefault(AiVendor.of(vendorCode), List.of()));
    }

    /** 按编码取预置模型；不存在返回 empty */
    public Optional<VendorPresetModelVO> find(String vendorCode, String modelCode) {
        return presetsOf(vendorCode).stream()
                .filter(preset -> preset.getModelCode().equals(modelCode))
                .findFirst();
    }

    private static VendorPresetModelVO preset(String modelCode, String displayName, int contextWindowTokens) {
        VendorPresetModelVO vo = new VendorPresetModelVO();
        vo.setModelCode(modelCode);
        vo.setDisplayName(displayName);
        vo.setContextWindowTokens(contextWindowTokens);
        vo.setInputPricePer1k(0);
        vo.setOutputPricePer1k(0);
        return vo;
    }
}

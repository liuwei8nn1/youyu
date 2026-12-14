package com.youyu.ai.infrastructure.external.adapter.graph;

import com.alibaba.cloud.ai.graph.CompileConfig;
import com.alibaba.cloud.ai.graph.CompiledGraph;
import com.alibaba.cloud.ai.graph.KeyStrategy;
import com.alibaba.cloud.ai.graph.KeyStrategyFactory;
import com.alibaba.cloud.ai.graph.StateGraph;
import com.alibaba.cloud.ai.graph.checkpoint.BaseCheckpointSaver;
import com.alibaba.cloud.ai.graph.checkpoint.config.SaverConfig;
import com.alibaba.cloud.ai.graph.exception.GraphStateException;
import com.alibaba.cloud.ai.graph.serializer.std.SpringAIStateSerializer;
import com.alibaba.cloud.ai.graph.state.strategy.ReplaceStrategy;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

import static com.alibaba.cloud.ai.graph.StateGraph.END;
import static com.alibaba.cloud.ai.graph.StateGraph.START;

/**
 * 会话图：{@code START → assistant → END}。
 * <p>
 * 现在只有一个节点，看着"多余"，但它换到的是后面三件事不用改结构：
 * <ul>
 *   <li><b>工具</b>：assistant 之后接 {@code tool} 节点 + 条件边，工具结果回填到 state 的 history；</li>
 *   <li><b>人机交互</b>：{@code CompileConfig.interruptBefore("tool")}，图会在这里存 checkpoint 并停住；</li>
 *   <li><b>恢复</b>：{@code updateState(config, 人工决策)} + {@code stream(null, config)} 从断点继续。</li>
 * </ul>
 * 这三件事都不需要动 Controller、SSE 协议和 {@code yy_ai_message} 表。
 * <p>
 * 序列化用 {@link SpringAIStateSerializer}：state 里存的是 Spring AI 的 {@link org.springframework.ai.chat.messages.Message}，
 * 默认的 Jackson 序列化器认不出来，checkpoint 落库会直接失败。
 */
@Slf4j
@Component
public class ConversationGraphFactory {

    @Resource
    private AssistantNode assistantNode;

    @Resource
    private ObjectProvider<BaseCheckpointSaver> checkpointSaver;

    private volatile CompiledGraph graph;

    /** 懒加载：图不可变，编译一次复用；首次调用时才建，避免影响启动 */
    public CompiledGraph graph() {
        CompiledGraph current = graph;
        if (current == null) {
            synchronized (this) {
                if (graph == null) {
                    graph = build();
                }
                current = graph;
            }
        }
        return current;
    }

    private CompiledGraph build() {
        KeyStrategyFactory strategies = () -> {
            Map<String, KeyStrategy> map = new HashMap<>();
            // 入参与本轮参数：每轮覆盖，不累积
            map.put(GraphKeys.INPUT, new ReplaceStrategy());
            map.put(GraphKeys.SYSTEM, new ReplaceStrategy());
            map.put(GraphKeys.REQUEST_ID, new ReplaceStrategy());
            map.put(GraphKeys.PRIMARY_PROVIDER, new ReplaceStrategy());
            map.put(GraphKeys.FALLBACK_PROVIDER, new ReplaceStrategy());
            map.put(GraphKeys.MODEL, new ReplaceStrategy());
            map.put(GraphKeys.TEMPERATURE, new ReplaceStrategy());
            map.put(GraphKeys.MAX_TOKENS, new ReplaceStrategy());
            // 历史窗口：节点已经裁好整轮边界，这里整体替换，避免无界增长
            map.put(GraphKeys.HISTORY, new ReplaceStrategy());
            map.put(GraphKeys.ANSWER, new ReplaceStrategy());
            map.put(GraphKeys.PROMPT_TOKENS, new ReplaceStrategy());
            map.put(GraphKeys.COMPLETION_TOKENS, new ReplaceStrategy());
            map.put(GraphKeys.USED_PROVIDER, new ReplaceStrategy());
            return map;
        };

        StateGraph stateGraph = new StateGraph(strategies, new SpringAIStateSerializer());

        CompileConfig.Builder compileConfig = CompileConfig.builder()
                // 单节点默认 2 步就够；留余量，将来加工具循环不至于一上来就撞上限
                .recursionLimit(12);

        BaseCheckpointSaver saver = checkpointSaver.getIfAvailable();
        if (saver != null) {
            compileConfig.saverConfig(SaverConfig.builder().register(saver).build());
        } else {
            log.warn("没有可用的 checkpoint saver，会话图以无状态方式运行（中断/恢复不可用）");
        }

        try {
            stateGraph
                    .addNode(GraphKeys.NODE_ASSISTANT, assistantNode)
                    .addEdge(START, GraphKeys.NODE_ASSISTANT)
                    .addEdge(GraphKeys.NODE_ASSISTANT, END);
            CompiledGraph compiled = stateGraph.compile(compileConfig.build());
            log.info("会话图已编译: nodes=[{}]", GraphKeys.NODE_ASSISTANT);
            return compiled;
        } catch (GraphStateException e) {
            // 图定义错误属于编码错误，启动即失败比运行期随机失败好
            throw new IllegalStateException("会话图构建/编译失败", e);
        }
    }
}
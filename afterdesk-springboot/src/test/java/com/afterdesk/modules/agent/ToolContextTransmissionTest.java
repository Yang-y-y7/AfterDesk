package com.afterdesk.modules.agent;

import com.alibaba.cloud.ai.graph.RunnableConfig;
import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.agent.tools.ToolContextHelper;
import com.afterdesk.modules.agent.application.ToolRuntime;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.tool.annotation.Tool;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * ToolContext 透传通道的可执行证明（ticket #10 / T5.1，D16）。
 *
 * 期望：TurnOrchestrator 每轮构建的 ToolRuntime 经
 * {@code RunnableConfig.builder().addMetadata("runtime", rt)} 挂载 →
 * agent-framework 构造 ToolContext 时注入本轮 RunnableConfig →
 * 工具方法以 ToolContext 参数拿到 runtime（{@code ToolContextHelper.getMetadata}）。
 *
 * 两段式 stub 模型驱动真实 ReactAgent 循环（第一轮返回工具调用、第二轮返回文本），
 * 探针工具在执行现场捕获 runtime——这是对「透传已字节码验证」事实的运行时回归网。
 */
class ToolContextTransmissionTest {

    /** 探针工具：捕获框架透传进来的 ToolRuntime */
    static class ProbeTools {
        final AtomicReference<ToolRuntime> captured = new AtomicReference<>();
        final AtomicInteger calls = new AtomicInteger();

        @Tool(description = "probe")
        public String probeTool(ToolContext context) {
            calls.incrementAndGet();
            captured.set(ToolContextHelper.getMetadataOrDefault(
                    context, "runtime", ToolRuntime.class, null));
            return "probe ok";
        }
    }

    /** 两段式 stub 模型：第一轮返回工具调用，第二轮返回最终文本 */
    static final class TwoStepStubModel implements ChatModel {
        final AtomicInteger round = new AtomicInteger();

        @Override
        public ChatResponse call(Prompt prompt) {
            if (round.incrementAndGet() == 1) {
                return new ChatResponse(List.of(new Generation(AssistantMessage.builder()
                        .toolCalls(List.of(new AssistantMessage.ToolCall(
                                "c1", "function", "probeTool", "{}")))
                        .build())));
            }
            return new ChatResponse(List.of(new Generation(new AssistantMessage("完成"))));
        }
    }

    @Test
    void runtimeFlowsThroughRunnableConfigToToolContext() throws Exception {
        ToolRuntime runtime = ToolRuntime.of(42L, 7L, null);

        ProbeTools probe = new ProbeTools();
        ReactAgent agent = ReactAgent.builder()
                .name("probe")
                .model(new TwoStepStubModel())
                .instruction("test")
                .methodTools(probe)
                .build();

        agent.call("触发", RunnableConfig.builder()
                .threadId("t-1")
                .addMetadata("runtime", runtime)
                .build());

        assertEquals(1, probe.calls.get(), "探针工具应被执行一次");
        ToolRuntime seen = probe.captured.get();
        assertNotNull(seen, "ToolRuntime 必须经 RunnableConfig.metadata → ToolContext 透传到工具");
        assertEquals(42L, seen.userId());
        assertEquals(7L, seen.sessionId());
    }
}

package com.afterdesk.modules.agent.application.tools;

import com.afterdesk.modules.agent.application.IntentDecision;
import com.afterdesk.modules.agent.application.IntentLabel;
import com.afterdesk.modules.agent.application.ToolRuntime;
import com.afterdesk.modules.conversation.application.TransferService;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 给大模型用的转人工工具：用户要求找客服时调用，把会话切到排队状态。
 * 每轮上下文经 ToolContext 透传显式取得（T5.2：不再依赖 ThreadLocal）。
 */
@Component
@RequiredArgsConstructor
public class TransferTools {

    private final TransferService transferService;

    @Tool(description = """
            把当前会话转接给人工客服。仅在这几种情况调用：
            用户明确要求转人工、用户情绪激烈或投诉、你确实无法处理（例如需要人工核实签收异常）。
            调用后系统会排队分配坐席，并把你已经掌握的信息交给坐席。
            原因分类由服务端意图识别决定，不要再自行填写；只需告诉系统安抚后用户是否仍情绪激动。
            """)
    public String transferToHuman(
            @ToolParam(description = "转接原因，一句话") String reason,
            @ToolParam(description = "安抚后用户是否仍情绪激动/要求升级处理：true 则按最高优先级排队") Boolean escalate,
            ToolContext context) {
        ToolRuntime rt = ToolRuntime.from(context);
        IntentLabel intent = resolveIntent(rt.intentDecision(), escalate);
        return rt.trace("transferToHuman",
                Map.of("reason", String.valueOf(reason), "escalate", String.valueOf(escalate),
                        "intent", intent.name()), () -> {
            int pos = transferService.requestHuman(
                    rt.userId(), rt.sessionId(),
                    reason == null ? "用户要求转人工" : reason,
                    intent.priority());
            return "已为用户转接人工客服，当前排队第 " + pos + " 位。请告诉用户稍候，并简要复述已掌握的信息。";
        });
    }

    /**
     * D20（ticket #13b）：排队优先级不再来自模型填写的字符串码——
     * 安抚后仍情绪激动按 COMPLAINT 升到最高档；其余取本轮意图分类结果；
     * 无分类结果（分类故障兜底前）按「其他」最低档。
     */
    static IntentLabel resolveIntent(IntentDecision decision, Boolean escalate) {
        if (Boolean.TRUE.equals(escalate)) return IntentLabel.COMPLAINT;
        return decision == null ? IntentLabel.OTHER : decision.intent();
    }
}

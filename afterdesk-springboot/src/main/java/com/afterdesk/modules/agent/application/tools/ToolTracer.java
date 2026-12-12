package com.afterdesk.modules.agent.application.tools;

import com.afterdesk.modules.agent.application.AgentContext;
import com.afterdesk.common.exception.BizException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.afterdesk.modules.conversation.domain.ChatFrame;
import com.afterdesk.modules.conversation.domain.port.FrameSinkPort;

import java.util.Map;
import java.util.function.Supplier;

/**
 * 工具调用追踪：把「调了哪个工具、参数是什么、结果如何」包装成 WS 帧推给前端，
 * 用户能看到 AI 正在查什么，出问题也方便排查。
 */
public final class ToolTracer {

    private static final Logger log = LoggerFactory.getLogger(ToolTracer.class);

    private ToolTracer() {}

    public static String trace(String tool, Map<String, Object> args, Supplier<String> body) {
        FrameSinkPort sink = AgentContext.sink();
        long start = System.currentTimeMillis();
        if (sink != null) {
            sink.toSession(ChatFrame.toolCallRunning(tool, args));
        }
        String result;
        try {
            result = body.get();
        } catch (Exception e) {
            // 技术异常（SQL、网络）不要把原文甩给用户，日志里留全量堆栈
            log.error("tool {} failed", tool, e);
            if (e instanceof BizException) {
                result = "工具执行失败：" + e.getMessage();
            } else {
                result = "工具暂时执行失败，请稍后重试；如果一直失败，可以转人工处理";
            }
        }
        if (sink != null) {
            String brief = result.length() > 300 ? result.substring(0, 300) + "…" : result;
            sink.toSession(ChatFrame.toolCallDone(tool, System.currentTimeMillis() - start, brief));
        }
        return result;
    }
}
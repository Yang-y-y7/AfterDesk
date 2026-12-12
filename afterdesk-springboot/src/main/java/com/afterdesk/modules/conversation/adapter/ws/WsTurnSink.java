package com.afterdesk.modules.conversation.adapter.ws;

import com.afterdesk.modules.conversation.domain.ChatFrame;
import com.afterdesk.modules.conversation.domain.port.FrameSinkPort;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

/**
 * WS 轮次出站视图（ticket #06 / T2.3）：绑定一条 WebSocket 连接的 {@link FrameSinkPort} 实现，
 * 替代旧 {@code ChatWebSocketHandler.sink()} lambda（旧 {@code FrameSink} 接口随之删除）。
 *
 * <p>toSession = 在本连接上序列化并发送（与旧行为逐字节一致：synchronized 串行写、
 * isOpen 检查、异常吞掉仅告警）；toUser / broadcast 委托给注册表。
 * 每次连接建立/收到帧时由 handler 构造，沿 handleSend → ReplyContext → AgentContext
 * 显式传递，工具代码经 AgentContext 取用（ThreadLocal 通道的拆除归 #10 ToolRuntime）。
 */
@Slf4j
@RequiredArgsConstructor
public class WsTurnSink implements FrameSinkPort {

    private final WebSocketSession session;
    private final ObjectMapper objectMapper;
    private final WsSessionRegistry registry;

    @Override
    public void toSession(ChatFrame frame) {
        try {
            String json = objectMapper.writeValueAsString(frame);
            synchronized (session) {
                if (session.isOpen()) {
                    session.sendMessage(new TextMessage(json));
                }
            }
        } catch (Exception e) {
            log.warn("ws send failed sid={}: {}", session.getId(), e.getMessage());
        }
    }

    @Override
    public void toUser(Long userId, ChatFrame frame) {
        registry.sendToUser(userId, frame);
    }

    @Override
    public void broadcast(ChatFrame frame) {
        registry.broadcast(frame);
    }
}

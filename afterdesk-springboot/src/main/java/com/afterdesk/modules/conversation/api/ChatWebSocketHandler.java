package com.afterdesk.modules.conversation.api;

import com.afterdesk.modules.conversation.application.TurnOrchestrator;
import com.afterdesk.modules.conversation.application.WsConnectionGate;
import com.afterdesk.modules.conversation.domain.ChatFrame;
import com.afterdesk.modules.conversation.domain.port.ClientConnection;
import com.afterdesk.modules.conversation.domain.port.FrameSinkPort;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.util.Map;
import java.util.concurrent.Executor;

/**
 * WebSocket 主处理器（PRD 5.1 conversation api 层）：握手后按帧类型分发（SEND / APPROVAL / PING）。
 * 编排经 TurnOrchestrator（application，ticket #07 T2.4），连接生命周期与轮次出站视图经
 * WsConnectionGate（application seam，api 不 import adapter——R2）；出站帧统一走具名
 * record（ChatFrame，ticket #06 / T2.3）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ChatWebSocketHandler extends TextWebSocketHandler {

    /** 会话属性键：缓存本连接的传输包装，保证建立/收发/关闭使用同一 wrapper 实例 */
    private static final String ATTR_CONNECTION = "clientConnection";

    private final ObjectMapper objectMapper;
    private final TurnOrchestrator turnOrchestrator;
    private final WsConnectionGate connections;
    @Qualifier("chatExecutor")
    private final Executor chatExecutor;

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        Long userId = userId(session);
        FrameSinkPort sink = connections.connected(userId, connection(session));
        sink.toSession(ChatFrame.ready(userId, (String) session.getAttributes().get("role")));
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {

        String traceId = "ws-" + session.getId().substring(0, Math.min(8, session.getId().length()));
        org.slf4j.MDC.put(com.afterdesk.platform.trace.TraceIdFilter.MDC_KEY, traceId);
        try {
            doHandle(session, message);
        } finally {
            org.slf4j.MDC.remove(com.afterdesk.platform.trace.TraceIdFilter.MDC_KEY);
        }
    }

    private void doHandle(WebSocketSession session, TextMessage message) throws Exception {
        Long userId = userId(session);
        FrameSinkPort sink = connections.turnSink(connection(session));

        Map<String, Object> frame;
        try {
            frame = objectMapper.readValue(message.getPayload(), Map.class);
        } catch (Exception e) {
            sink.toSession(ChatFrame.error(40000, "帧格式错误"));
            return;
        }
        String type = String.valueOf(frame.get("type"));

        if ("PING".equalsIgnoreCase(type)) {
            sink.toSession(ChatFrame.pong());
            return;
        }
        if (!"SEND".equalsIgnoreCase(type)) {
            sink.toSession(ChatFrame.error(40000, "未知帧类型：" + type));
            return;
        }

        Object sid = frame.get("sessionId");
        String content = (String) frame.get("content");
        if (sid == null || content == null || content.isBlank()) {
            sink.toSession(ChatFrame.error(40000, "sessionId 与 content 不能为空"));
            return;
        }
        Long sessionId = Long.valueOf(String.valueOf(sid));
        String clientMsgId = (String) frame.getOrDefault("clientMsgId", "c-" + System.nanoTime());

        chatExecutor.execute(() -> turnOrchestrator.handleSend(userId, sessionId, clientMsgId, content, sink));
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        connections.disconnected(userId(session), connection(session));
    }

    /** 同一会话复用同一 ClientConnection 包装（attributes 缓存 + 缓存缺失时原子放入） */
    private ClientConnection connection(WebSocketSession session) {
        return (ClientConnection) session.getAttributes().computeIfAbsent(
                ATTR_CONNECTION, key -> new WebSocketClientConnection(session));
    }

    private Long userId(WebSocketSession session) {
        return (Long) session.getAttributes().get("userId");
    }
}

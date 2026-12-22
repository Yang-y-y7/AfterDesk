package com.afterdesk.modules.conversation.adapter.ws;

import com.afterdesk.modules.conversation.domain.ChatFrame;
import com.afterdesk.modules.conversation.domain.port.ClientConnection;
import com.afterdesk.modules.conversation.domain.port.FrameSinkPort;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * WS 轮次出站视图（ticket #06 / T2.3）：绑定一条 WS 连接的 {@link FrameSinkPort} 实现，
 * 替代旧 {@code ChatWebSocketHandler.sink()} lambda（旧 {@code FrameSink} 接口随之删除）。
 *
 * <p>toSession = 在本连接上序列化并发送（与旧行为逐字节一致：连接实现负责串行写与
 * isOpen 检查，异常由本类捕获并仅告警）；toUser / broadcast 委托给注册表。
 * 每次连接建立/收到帧时由 WsConnectionGate 构造，沿 handleSend → ReplyContext 显式传递，
 * 工具代码经 ToolRuntime 取用（T5.2 起不再有 ThreadLocal）。
 */
@Slf4j
@RequiredArgsConstructor
public class WsTurnSink implements FrameSinkPort {

    private final ClientConnection connection;
    private final ObjectMapper objectMapper;
    private final WsSessionRegistry registry;

    @Override
    public void toSession(ChatFrame frame) {
        try {
            String json = objectMapper.writeValueAsString(frame);
            connection.sendText(json);
        } catch (Exception e) {
            log.warn("ws send failed sid={}: {}", connection.id(), e.getMessage());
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

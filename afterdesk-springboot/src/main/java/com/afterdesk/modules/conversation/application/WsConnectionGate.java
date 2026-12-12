package com.afterdesk.modules.conversation.application;

import com.afterdesk.modules.conversation.adapter.ws.WsSessionRegistry;
import com.afterdesk.modules.conversation.adapter.ws.WsTurnSink;
import com.afterdesk.modules.conversation.domain.port.FrameSinkPort;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.socket.WebSocketSession;

/**
 * WS 连接生命周期 seam（ticket #07）：api 层的 WS Handler 经本服务完成
 * 连接注册/注销与轮次出站视图的创建——api 只见本类与 domain port，不 import adapter（R2）。
 *
 * <p>application 层允许触碰 adapter 与框架类型（R3 装配方向），传输细节留在这里。
 */
@Service
@RequiredArgsConstructor
public class WsConnectionGate {

    private final WsSessionRegistry registry;
    private final ObjectMapper objectMapper;

    /** 连接建立：注册进在线表，并返回绑定该连接的轮次出站视图（toSession/toUser/broadcast） */
    public FrameSinkPort connected(Long userId, WebSocketSession session) {
        registry.register(userId, session);
        return turnSink(session);
    }

    /** 按消息构建轮次出站视图（无注册副作用，与旧行为一致：每消息一个 sink 实例） */
    public FrameSinkPort turnSink(WebSocketSession session) {
        return new WsTurnSink(session, objectMapper, registry);
    }

    /** 连接关闭：移出在线表 */
    public void disconnected(Long userId, WebSocketSession session) {
        registry.unregister(userId, session);
    }
}

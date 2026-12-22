package com.afterdesk.modules.conversation.application;

import com.afterdesk.modules.conversation.adapter.ws.WsSessionRegistry;
import com.afterdesk.modules.conversation.adapter.ws.WsTurnSink;
import com.afterdesk.modules.conversation.domain.port.ClientConnection;
import com.afterdesk.modules.conversation.domain.port.FrameSinkPort;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * WS 连接生命周期 seam（ticket #07）：api 层的 WS Handler 经本服务完成
 * 连接注册/注销与轮次出站视图的创建——api 只见本类与 domain port，不 import adapter（R2）。
 *
 * <p>本类只面向零框架的 {@link ClientConnection}，Spring 会话类型由 api 层包装后传入（ticket 02：R5 去 Web 类型）。
 */
@Service
@RequiredArgsConstructor
public class WsConnectionGate {

    private final WsSessionRegistry registry;
    private final ObjectMapper objectMapper;

    /** 连接建立：注册进在线表，并返回绑定该连接的轮次出站视图（toSession/toUser/broadcast） */
    public FrameSinkPort connected(Long userId, ClientConnection session) {
        registry.register(userId, session);
        return turnSink(session);
    }

    /** 按消息构建轮次出站视图（无注册副作用，与旧行为一致：每消息一个 sink 实例） */
    public FrameSinkPort turnSink(ClientConnection session) {
        return new WsTurnSink(session, objectMapper, registry);
    }

    /** 连接关闭：移出在线表 */
    public void disconnected(Long userId, ClientConnection session) {
        registry.unregister(userId, session);
    }
}

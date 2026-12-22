package com.afterdesk.modules.conversation.api;

import com.afterdesk.modules.conversation.domain.port.ClientConnection;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.util.Objects;

/**
 * {@link ClientConnection} 的 WebSocket 传输实现（ticket 02）：包住 Spring 的
 * {@link WebSocketSession}，让 application/domain 只依赖不依赖框架的连接端口。
 *
 * <p>相等/哈希按底层会话对象身份（在线表注销依赖同一连接身份）；{@link #sendText(String)}
 * 在底层会话对象上加锁并在锁内检查 isOpen，保持同一连接并发发送的串行语义；不吞异常，
 * 由调用点保留原有的 warn / ignore 日志与容错策略。
 */
public final class WebSocketClientConnection implements ClientConnection {

    private final WebSocketSession session;

    public WebSocketClientConnection(WebSocketSession session) {
        this.session = Objects.requireNonNull(session, "session");
    }

    @Override
    public String id() {
        return session.getId();
    }

    @Override
    public boolean isOpen() {
        return session.isOpen();
    }

    @Override
    public void sendText(String json) throws IOException {
        synchronized (session) {
            if (session.isOpen()) {
                session.sendMessage(new TextMessage(json));
            }
        }
    }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof WebSocketClientConnection other && session == other.session);
    }

    @Override
    public int hashCode() {
        return System.identityHashCode(session);
    }
}

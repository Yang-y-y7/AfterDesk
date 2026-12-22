package com.afterdesk.modules.conversation.adapter.ws;

import com.afterdesk.modules.conversation.api.WebSocketClientConnection;
import com.afterdesk.modules.conversation.domain.port.ClientConnection;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * WS 连接表与 {@link WebSocketClientConnection} 包装契约测试（ticket 02）：
 * 等价 wrapper 注销必须清空在线表；相等/哈希委托底层会话；发送只在会话打开时执行且异常上抛。
 */
class WsSessionRegistryTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final WsSessionRegistry registry = new WsSessionRegistry(objectMapper);

    @Test
    void unregistersConnectionWhenGivenEquivalentWrapper() {
        WebSocketSession session = Mockito.mock(WebSocketSession.class);
        when(session.getId()).thenReturn("sid-1");

        registry.register(7L, new WebSocketClientConnection(session));
        assertThat(registry.isOnline(7L)).isTrue();

        registry.unregister(7L, new WebSocketClientConnection(session));
        assertThat(registry.isOnline(7L)).isFalse();
        assertThat(registry.count(7L)).isZero();
    }

    @Test
    void unregistersByConnectionEqualityForFakeConnection() {
        FakeConnection first = new FakeConnection("conn-1");
        FakeConnection sameIdentity = new FakeConnection("conn-1");

        registry.register(7L, first);
        registry.unregister(7L, sameIdentity);

        assertThat(registry.isOnline(7L)).isFalse();
    }

    @Test
    void wrapperEqualityAndHashDelegateToUnderlyingSessionIdentity() {
        WebSocketSession session = Mockito.mock(WebSocketSession.class);
        WebSocketSession other = Mockito.mock(WebSocketSession.class);

        WebSocketClientConnection a = new WebSocketClientConnection(session);
        WebSocketClientConnection b = new WebSocketClientConnection(session);
        WebSocketClientConnection c = new WebSocketClientConnection(other);

        assertThat(a).isEqualTo(b);
        assertThat(a.hashCode()).isEqualTo(b.hashCode());
        assertThat(a).isNotEqualTo(c);
    }

    @Test
    void sendTextSendsJsonOnlyWhileSessionIsOpen() throws Exception {
        WebSocketSession session = Mockito.mock(WebSocketSession.class);
        when(session.isOpen()).thenReturn(true);

        new WebSocketClientConnection(session).sendText("{\"type\":\"PONG\"}");

        ArgumentCaptor<TextMessage> captor = ArgumentCaptor.forClass(TextMessage.class);
        verify(session).sendMessage(captor.capture());
        assertThat(captor.getValue().getPayload()).isEqualTo("{\"type\":\"PONG\"}");

        WebSocketSession closed = Mockito.mock(WebSocketSession.class);
        when(closed.isOpen()).thenReturn(false);

        new WebSocketClientConnection(closed).sendText("{\"type\":\"PONG\"}");

        verify(closed, never()).sendMessage(any());
    }

    @Test
    void sendTextPropagatesIOException() throws Exception {
        WebSocketSession session = Mockito.mock(WebSocketSession.class);
        when(session.isOpen()).thenReturn(true);
        doThrow(new IOException("boom")).when(session).sendMessage(any());

        assertThatThrownBy(() -> new WebSocketClientConnection(session).sendText("{}"))
                .isInstanceOf(IOException.class)
                .hasMessage("boom");
    }

    private static final class FakeConnection implements ClientConnection {
        private final String id;

        FakeConnection(String id) {
            this.id = id;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public boolean isOpen() {
            return true;
        }

        @Override
        public void sendText(String json) {
            // no-op test double
        }

        @Override
        public boolean equals(Object o) {
            return this == o || (o instanceof FakeConnection f && Objects.equals(id, f.id));
        }

        @Override
        public int hashCode() {
            return Objects.hash(id);
        }
    }
}

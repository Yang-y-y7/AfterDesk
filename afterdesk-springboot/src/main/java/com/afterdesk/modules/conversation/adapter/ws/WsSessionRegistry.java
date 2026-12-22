package com.afterdesk.modules.conversation.adapter.ws;

import com.afterdesk.modules.conversation.domain.ChatFrame;
import com.afterdesk.modules.conversation.domain.port.ClientConnection;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * 在线连接表：用户/坐席 id → WS 连接。用于把消息推给指定的人（比如转人工通知坐席）。
 *
 * <p>ticket #06（T2.3）起退为 {@link FrameRouter} 的传输 adapter：只负责「连接表 + 序列化 +
 * 逐连接发送」，路由语义由 FrameSinkPort 定义；业务代码不直接注入本类。
 * ticket 02 起集合元素改为零框架的 {@link ClientConnection}，注销按连接相等语义命中。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WsSessionRegistry {

    private final ObjectMapper objectMapper;
    private final Map<Long, Set<ClientConnection>> byUser = new ConcurrentHashMap<>();

    public void register(Long userId, ClientConnection session) {
        byUser.computeIfAbsent(userId, k -> new CopyOnWriteArraySet<>()).add(session);
        log.debug("ws open user={} sid={} total={}", userId, session.id(), count(userId));
    }

    public void unregister(Long userId, ClientConnection session) {
        Set<ClientConnection> set = byUser.get(userId);
        if (set != null) {
            set.remove(session);
            if (set.isEmpty()) {
                byUser.remove(userId);
            }
        }
        log.debug("ws close user={} sid={}", userId, session.id());
    }

    public int count(Long userId) {
        Set<ClientConnection> set = byUser.get(userId);
        return set == null ? 0 : set.size();
    }

    public boolean isOnline(Long userId) {
        return count(userId) > 0;
    }

    public void broadcast(ChatFrame frame) {
        try {
            String json = objectMapper.writeValueAsString(frame);
            for (Map.Entry<Long, Set<ClientConnection>> e : byUser.entrySet()) {
                for (ClientConnection s : e.getValue()) {
                    if (!s.isOpen()) continue;
                    try {
                        s.sendText(json);
                    } catch (Exception ignored) {
                    }
                }
            }
        } catch (Exception e) {
            log.warn("broadcast failed: {}", e.getMessage());
        }
    }

    public void sendToUser(Long userId, ChatFrame frame) {
        Set<ClientConnection> sessions = byUser.get(userId);
        if (sessions == null || sessions.isEmpty()) return;
        try {
            String json = objectMapper.writeValueAsString(frame);
            for (ClientConnection s : sessions) {
                if (!s.isOpen()) continue;
                s.sendText(json);
            }
        } catch (Exception e) {
            log.warn("push to user {} failed: {}", userId, e.getMessage());
        }
    }
}
package com.afterdesk.modules.conversation.adapter.ws;

import com.afterdesk.modules.conversation.domain.ChatFrame;
import com.afterdesk.modules.conversation.domain.port.FrameSinkPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 统一出站路由（PRD D23 / ticket #06，T2.3）：{@link FrameSinkPort} 在 conversation 域内的单例实现。
 *
 * <p>toUser / broadcast 经 {@link WsSessionRegistry}（传输 adapter）送达；toSession 只在
 * WS 轮次上下文有意义——由 {@code ChatWebSocketHandler} 经 {@link WsTurnSink} 创建轮次视图，
 * 单例上没有「当前连接」概念，调用即编程错误，快速失败。
 *
 * <p>服务层（转人工/审批/工作台等）注入本类型所实现的 {@code FrameSinkPort}，
 * 不接触 WebSocket 传输细节。
 */
@Component
@RequiredArgsConstructor
public class FrameRouter implements FrameSinkPort {

    private final WsSessionRegistry registry;

    @Override
    public void toSession(ChatFrame frame) {
        throw new UnsupportedOperationException(
                "toSession 仅在 WS 轮次上下文可用（由 ChatWebSocketHandler 经 WsTurnSink 提供轮次视图）；"
                        + "服务侧请使用 toUser/broadcast");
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

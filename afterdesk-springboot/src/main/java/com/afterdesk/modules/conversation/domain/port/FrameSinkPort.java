package com.afterdesk.modules.conversation.domain.port;

import com.afterdesk.modules.conversation.domain.ChatFrame;

/**
 * 出站帧端口（PRD D23 / ticket #06，T2.3）：conversation 域对外的唯一出站 seam。
 *
 * <p>零框架接口；实现在 {@code conversation/adapter/ws}（FrameRouter 单例 + WsTurnSink 轮次视图）。
 * agent 域只依赖本 port，方向固定 agent→conversation 单向，conversation 永不反向依赖 agent
 * （slices 无环卡点 R0 对 conversation/agent 生效）。
 *
 * <p>三种路由语义：
 * <ul>
 *   <li>{@link #toSession} —— 本轮 WebSocket 连接（仅 WS 轮次上下文可用；WS 入口经
 *       FrameRouter/WsTurnSink 创建的轮次视图提供。服务层单例上调用视为编程错误）</li>
 *   <li>{@link #toUser} —— 该用户当前全部在线连接</li>
 *   <li>{@link #broadcast} —— 全部在线连接</li>
 * </ul>
 */
public interface FrameSinkPort {

    void toSession(ChatFrame frame);

    void toUser(Long userId, ChatFrame frame);

    void broadcast(ChatFrame frame);
}

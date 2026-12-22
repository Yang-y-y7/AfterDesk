package com.afterdesk.modules.conversation.application;
import com.afterdesk.modules.conversation.domain.ChatFrame;
import com.afterdesk.modules.conversation.domain.ConversationEvent;
import com.afterdesk.modules.conversation.domain.ConversationState;
import com.afterdesk.modules.conversation.domain.ConversationTransition;
import com.afterdesk.modules.conversation.domain.port.FrameSinkPort;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.afterdesk.modules.conversation.adapter.persistence.ChatSession;
import com.afterdesk.modules.conversation.adapter.mapper.ChatSessionMapper;
import com.afterdesk.modules.conversation.api.SessionResponse;
import com.afterdesk.platform.exception.BizException;
import com.afterdesk.platform.util.Ids;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 会话的生命周期：创建、查询、改状态（AI / 排队 / 人工 / 已结束）、重开、关闭。
 * 所有对外方法都带 userId 判断，避免越权读别人的会话。
 */
@Service
@RequiredArgsConstructor
public class ChatSessionService {

    private final ChatSessionMapper sessionMapper;
    private final FrameSinkPort frames;

    /** 新建会话，初始状态 AI */
    public SessionResponse create(Long userId) {
        ChatSession s = new ChatSession();
        s.setSessionNo(Ids.session());
        s.setUserId(userId);
        s.setStatus(ConversationState.AI.name());
        s.setPriority(0);
        s.setUnreadForAgent(0);
        s.setVersion(0);
        s.setLastMessageAt(LocalDateTime.now());
        sessionMapper.insert(s);
        return ConversationAssembler.session(s);
    }

    /** 按 id 取，不校验归属，内部流程用 */
    public ChatSession getById(Long sessionId) {
        ChatSession s = sessionMapper.selectById(sessionId);
        if (s == null) throw BizException.notFound("会话不存在");
        return s;
    }

    /** 取会话并校验归属，对不上按不存在处理 */
    public ChatSession getOwned(Long userId, Long sessionId) {
        ChatSession s = sessionMapper.selectById(sessionId);
        if (s == null) {
            throw BizException.notFound("会话不存在");
        }
        if (!s.getUserId().equals(userId)) {
            throw BizException.forbidden("无权访问该会话");
        }
        return s;
    }

    /** 我的会话列表 */
    public List<SessionResponse> listMine(Long userId) {
        return sessionMapper.selectList(Wrappers.<ChatSession>lambdaQuery()
                .eq(ChatSession::getUserId, userId)
                .orderByDesc(ChatSession::getLastMessageAt)
                .last("limit 50"))
                .stream().map(ConversationAssembler::session).toList();
    }

    /** 更新最后一条消息与活跃时间，会话列表排序用 */
    public void touch(Long sessionId, String lastMessage) {
        ChatSession patch = new ChatSession();
        patch.setId(sessionId);
        patch.setLastMessage(truncate(lastMessage, 200));
        patch.setLastMessageAt(LocalDateTime.now());
        sessionMapper.updateById(patch);
    }

    /** 删除会话；人工服务中不允许删 */
    public void delete(Long userId, Long sessionId) {
        ChatSession s = getOwned(userId, sessionId);
        if (ConversationState.AGENT.name().equals(s.getStatus())) {
            throw BizException.conflict("会话正在人工服务中，暂不能删除");
        }
        sessionMapper.deleteById(s.getId());
    }

    /** 已结束的会话重新开启：状态回 AI，历史保留；非 CLOSED 态按转移表幂等原样返回 */
    @Transactional
    public SessionResponse reopen(Long userId, Long sessionId) {
        ChatSession s = getOwned(userId, sessionId);
        ConversationTransition.TransitionResult tr = ConversationTransition.find(
                ConversationState.valueOf(s.getStatus()), ConversationEvent.SESSION_REOPENED);
        if (tr.outcome() == ConversationTransition.TransitionResult.Outcome.UNCHANGED) {
            return ConversationAssembler.session(s);
        }
        sessionMapper.update(null, Wrappers.<ChatSession>lambdaUpdate()
                .set(ChatSession::getStatus, tr.target().name())
                .set(ChatSession::getTransferReason, null)
                .set(ChatSession::getPriority, 0)
                .eq(ChatSession::getId, sessionId));
        return ConversationAssembler.session(sessionMapper.selectById(sessionId));
    }

    /**
     * 坐席访问会话的统一校验（票 05b 从 WorkbenchController 下移，api 层不触碰持久化实体）：
     * 同一归属规则只写一处，避免查看与回复两条路径各维护一份。
     *
     * @param me        当前登录用户 id
     * @param role      当前角色（ADMIN 可跨坐席查看/回复）
     * @param sessionId 会话 id
     * @param reply     true 表示坐席回复场景，额外要求会话处于人工服务中
     * @return 会话属主（顾客）userId，供推帧使用
     */
    public long assertAgentAccess(Long me, String role, Long sessionId, boolean reply) {
        ChatSession s = getById(sessionId);
        // 回复路径先判状态：关闭/未接管要给出比「他人接待」更准确的原因（保持原回复校验的报错顺序）
        if (reply) {
            if (ConversationState.CLOSED.name().equals(s.getStatus())) {
                throw BizException.conflict("会话已结束，不能再回复");
            }
            if (!ConversationState.AGENT.name().equals(s.getStatus())) {
                throw BizException.conflict("会话不在人工服务中");
            }
        }
        if (!"ADMIN".equals(role) && s.getAgentId() != null && !s.getAgentId().equals(me)) {
            throw BizException.conflict("该会话由其他坐席接待");
        }
        return s.getUserId();
    }

    /** 关闭会话：置为已结束并通知正在服务的坐席；CLOSED 重复关闭按转移表幂等返回 */
    public void close(Long userId, Long sessionId) {
        ChatSession s = getOwned(userId, sessionId);
        ConversationTransition.TransitionResult tr = ConversationTransition.find(
                ConversationState.valueOf(s.getStatus()), ConversationEvent.SESSION_CLOSED);
        if (tr.outcome() == ConversationTransition.TransitionResult.Outcome.UNCHANGED) return;
        ChatSession patch = new ChatSession();
        patch.setId(s.getId());
        patch.setStatus(tr.target().name());
        patch.setTransferReason(null);
        patch.setPriority(0);
        sessionMapper.updateById(patch);

        // 用户关闭会话时，正在服务的坐席要立刻收到通知，否则他还在对着空会话打字
        if (s.getAgentId() != null) {
            frames.toUser(s.getAgentId(), ChatFrame.sessionClosed(sessionId, "user"));
        }
        frames.broadcast(ChatFrame.queueChanged(LocalDateTime.now().toString()));
    }

    private String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }

}
package com.afterdesk.modules.conversation.application;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.afterdesk.modules.conversation.adapter.persistence.ChatMessage;
import com.afterdesk.modules.conversation.application.SessionSummaryCodec;
import com.afterdesk.modules.conversation.domain.ChatFrame;
import com.afterdesk.modules.conversation.domain.ConversationState;
import com.afterdesk.modules.conversation.domain.ConversationEvent;
import com.afterdesk.modules.conversation.domain.ConversationTransition;
import com.afterdesk.modules.conversation.domain.MessageRole;
import com.afterdesk.modules.conversation.domain.port.FrameSinkPort;
import com.afterdesk.modules.conversation.adapter.persistence.ChatSession;
import com.afterdesk.modules.conversation.adapter.mapper.ChatSessionMapper;
import com.afterdesk.modules.conversation.application.ChatMessageService;
import com.afterdesk.platform.api.ResultCode;
import com.afterdesk.platform.exception.BizException;
import com.afterdesk.modules.identity.adapter.persistence.SysUser;
import com.afterdesk.modules.identity.adapter.mapper.SysUserMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 转人工：排队、取消排队、坐席接管、结束会话，以及交接摘要。
 * 排队按「优先级 + 等待时间」排序；接管要校验坐席的最大并发数。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TransferService {

    private static final String ONLINE_KEY = "afterdesk:agent:online:";
    private static final Duration HEARTBEAT_TTL = Duration.ofSeconds(90);

    private final ChatSessionMapper sessionMapper;
    private final ChatMessageService messageService;
    private final SysUserMapper userMapper;
    private final FrameSinkPort frames;
    private final StringRedisTemplate redis;
    private final ChatModel chatModel;
    private final ObjectMapper objectMapper;

    /** 按钮转人工（无分类结果）固定按「明确要求人工」档排队（D20：REQUEST_HUMAN=90，与 IntentLabel.priority() 同源）。 */
    private static final int REQUEST_HUMAN_PRIORITY = 90;

    private static String truncate(String text, int max) {
        if (text == null) return null;
        return text.length() <= max ? text : text.substring(0, max);
    }

    /**
     * 转人工：顾客侧按钮触发（ChatController）。按钮无分类结果，D20 固定按
     * 「明确要求人工」REQUEST_HUMAN=90 排队。conversation 域不得反向 import agent
     * 域类型（R0 单向约束），意图档位由调用方经 intent.priority() 传入（票 05a）。
     */
    @Transactional
    public int requestHuman(Long userId, Long sessionId, String reason) {
        return requestHuman(userId, sessionId, reason, REQUEST_HUMAN_PRIORITY);
    }

    /** 转人工：按调用方传入的优先级排队（D20，票 05a：IntentLabel.priority() 为唯一档位事实源）；非正数按「其他」10 兜底 */
    @Transactional
    public int requestHuman(Long userId, Long sessionId, String reason, int priority) {
        ChatSession s = sessionMapper.selectById(sessionId);
        if (s == null || !s.getUserId().equals(userId)) throw BizException.notFound("会话不存在");
        // 合法性与目标态统一走转移表（D24 / 票 05）：AI/WAITING/CLOSED→WAITING；AGENT 是幂等组，返回 0
        ConversationTransition.TransitionResult tr = ConversationTransition.find(
                ConversationState.valueOf(s.getStatus()), ConversationEvent.TRANSFER_REQUESTED);
        if (tr.outcome() == ConversationTransition.TransitionResult.Outcome.UNCHANGED) return 0;

        // 优先级由调用方传 intent.priority()（D20）：不接受前端/模型自由填写的字符串码；非正数按「其他」10 兜底（等价原 intent 为空的语义）
        if (priority <= 0) {
            priority = 10;
        }
        // 原因是大模型写的一整句话，可能很长，库里字段放不下会直接报 SQL 错
        String safeReason = truncate(reason, 200);
        // 并发守卫（PRD T2.1）：CAS 以读到的当前态为前提，抢不到 = 状态刚被接管/关闭，明确冲突而非静默覆盖
        int queued = sessionMapper.update(null, Wrappers.<ChatSession>lambdaUpdate()
                .set(ChatSession::getStatus, tr.target().name())
                .set(ChatSession::getTransferReason, safeReason)
                .set(ChatSession::getPriority, priority)
                .eq(ChatSession::getId, sessionId)
                .eq(ChatSession::getStatus, s.getStatus()));
        if (queued == 0) {
            throw BizException.conflict("会话状态刚发生变化，请刷新后重试");
        }

        int position = queuePosition(priority, sessionId);
        frames.toUser(userId, ChatFrame.queueStatus(position, safeReason, priority));
        notifyQueueChanged();
        log.info("session {} queued for human, reason={} priority={} pos={}", sessionId, safeReason, priority, position);
        return position;
    }

    @Transactional
    public void cancelTransfer(Long userId, Long sessionId) {
        ChatSession s = sessionMapper.selectById(sessionId);
        if (s == null || !s.getUserId().equals(userId)) throw BizException.notFound("会话不存在");
        // 已结束的会话不能再取消排队，给出明确提示而不是「当前不在排队中」
        if (ConversationState.CLOSED.name().equals(s.getStatus())) throw BizException.conflict("会话已结束，无法取消排队");
        // 其余非法组合（AI/AGENT 取消排队）统一按「不在排队中」翻译；目标态由转移表给出
        ConversationTransition.TransitionResult tr = ConversationTransition.find(
                ConversationState.valueOf(s.getStatus()), ConversationEvent.QUEUE_CANCELLED);
        if (tr == null) throw BizException.conflict("当前不在排队中");

        sessionMapper.update(null, Wrappers.<ChatSession>lambdaUpdate()
                .set(ChatSession::getStatus, tr.target().name())
                .set(ChatSession::getTransferReason, null)
                .set(ChatSession::getPriority, 0)
                .eq(ChatSession::getId, sessionId)
                .eq(ChatSession::getStatus, s.getStatus()));

        frames.toUser(userId, ChatFrame.queueCanceled());
        notifyQueueChanged();
        log.info("session {} canceled transfer", sessionId);
    }

    public int queuePosition(int priority, Long sessionId) {
        Long ahead = sessionMapper.selectCount(Wrappers.<ChatSession>lambdaQuery()
                .eq(ChatSession::getStatus, ConversationState.WAITING.name())
                .and(w -> w.gt(ChatSession::getPriority, priority)
                        .or(x -> x.eq(ChatSession::getPriority, priority)
                                .lt(ChatSession::getId, sessionId))));
        return ahead == null ? 1 : ahead.intValue() + 1;
    }

    /** 排队中的会话，按优先级和时间排序 */
    public List<SessionVO> waiting() {
        return sessionMapper.selectList(Wrappers.<ChatSession>lambdaQuery()
                .eq(ChatSession::getStatus, ConversationState.WAITING.name())
                .orderByDesc(ChatSession::getPriority)
                .orderByAsc(ChatSession::getId)
                .last("limit 50"))
                .stream().map(SessionVO::of).toList();
    }

    public List<SessionVO> mySessions(Long agentId) {
        return sessionMapper.selectList(Wrappers.<ChatSession>lambdaQuery()
                .eq(ChatSession::getAgentId, agentId)
                .eq(ChatSession::getStatus, ConversationState.AGENT.name())
                .orderByDesc(ChatSession::getUpdatedAt)
                .last("limit 20"))
                .stream().map(SessionVO::of).toList();
    }

    @Transactional
    public java.util.Map<String, Object> accept(Long agentId, Long sessionId) {
        SysUser agent = userMapper.selectById(agentId);
        if (agent == null) throw BizException.notFound("坐席不存在");

        ChatSession s = sessionMapper.selectById(sessionId);
        if (s == null) throw BizException.notFound("会话不存在");
        if (ConversationState.AGENT.name().equals(s.getStatus())) throw BizException.conflict("会话已被其他坐席接管");
        // 非排队态接管按转移表判定为非法（AGENT 已在上方给出专属文案）
        ConversationTransition.TransitionResult tr = ConversationTransition.find(
                ConversationState.valueOf(s.getStatus()), ConversationEvent.AGENT_JOINED);
        if (tr == null) throw BizException.conflict("会话不在排队中");

        // 坐席有最大并发接待数，超了不允许再接管
        Long serving = sessionMapper.selectCount(Wrappers.<ChatSession>lambdaQuery()
                .eq(ChatSession::getAgentId, agentId)
                .eq(ChatSession::getStatus, ConversationState.AGENT.name()));
        int max = agent.getMaxConcurrent() == null ? 5 : agent.getMaxConcurrent();
        if (serving != null && serving >= max) {
            throw new BizException(ResultCode.CONFLICT, "已达到最大接待数 " + max);
        }

        // 并发守卫（PRD T2.1/R15）：条件更新抢占——两坐席同时接管只有 CAS 命中的那个成功
        int claimed = sessionMapper.update(null, Wrappers.<ChatSession>lambdaUpdate()
                .set(ChatSession::getStatus, tr.target().name())
                .set(ChatSession::getAgentId, agentId)
                .set(ChatSession::getUnreadForAgent, 0)
                .eq(ChatSession::getId, sessionId)
                .eq(ChatSession::getStatus, s.getStatus()));
        if (claimed == 0) {
            throw BizException.conflict("会话刚被其他坐席接管，请刷新工作台");
        }

        frames.toUser(s.getUserId(), ChatFrame.agentJoined(agentId, agent.getNickname()));

        notifyQueueChanged();
        log.info("agent {} accepted session {}", agentId, sessionId);

        Long sid = sessionId;
        Long aid = agentId;
        // 交接摘要要调大模型、很慢，所以异步生成：接管接口立即返回，算完再推给坐席
        java.util.concurrent.CompletableFuture.runAsync(() -> {

            java.util.Map<String, String> mdc = org.slf4j.MDC.getCopyOfContextMap();
            if (mdc != null) org.slf4j.MDC.setContextMap(mdc);
            try {
                String summary = buildHandoffSummary(sid);
                ChatSession sum = new ChatSession();
                sum.setId(sid);
                // 双 key 结构（T7.1/D19）：handoff 归一写入并保留 rolling（fresh 读避免覆盖并发滚动摘要）
                ChatSession fresh = sessionMapper.selectById(sid);
                sum.setAiSummary(SessionSummaryCodec.withHandoff(
                        fresh == null ? null : fresh.getAiSummary(),
                        summary, LocalDateTime.now().toString()));
                sessionMapper.updateById(sum);

                frames.toUser(aid, ChatFrame.sessionSummary(sid, summary));
                log.info("handoff summary ready session={} len={}", sid, summary.length());
            } catch (Exception e) {
                log.warn("handoff summary failed session={}: {}", sid, e.getMessage());
            } finally {
                org.slf4j.MDC.clear();
            }
        });

        ChatSession result = sessionMapper.selectById(sessionId);
        return java.util.Map.of("sessionId", result.getId(),
                "status", result.getStatus(),
                "summary", result.getAiSummary() == null ? "" : result.getAiSummary());
    }

    public String buildHandoffSummary(Long sessionId) {
        List<ChatMessage> history = messageService.history(sessionId, 8);
        if (history.isEmpty()) return "无历史对话";
        StringBuilder raw = new StringBuilder();
        for (ChatMessage m : history) {
            raw.append("USER".equals(m.getRole()) ? "用户：" : "客服：")
               .append(m.getContent() == null ? "" : m.getContent().replace("\n", " "))
               .append("\n");
        }
        try {
            String prompt = """
                    下面是一段电商售后对话。请用 3 句话总结，供人工客服接手时快速了解情况。
                    要求：包含用户诉求、涉及订单/商品、AI 已做了什么、还差什么。不要寒暄。
                    对话：
                    %s
                    """.formatted(raw);
            String out = chatModel.call(prompt);
            return out == null || out.isBlank() ? raw.toString() : out.trim();
        } catch (Exception e) {
            log.warn("handoff summary failed: {}", e.getMessage());
            return raw.toString();
        }
    }

    public ChatSession summaryOf(Long sessionId) {
        return sessionMapper.selectById(sessionId);
    }

    /** 接管后拉取交接摘要（票 05b：从 WorkbenchController 下移，读 handoff 双 key 归一） */
    public String handoffRaw(Long sessionId) {
        ChatSession s = summaryOf(sessionId);
        return s == null ? null : SessionSummaryCodec.readHandoff(s.getAiSummary());
    }

    public void heartbeat(Long agentId) {
        redis.opsForValue().set(ONLINE_KEY + agentId, "1", HEARTBEAT_TTL);
        SysUser patch = new SysUser();
        patch.setId(agentId);
        patch.setAgentStatus("ONLINE");
        userMapper.updateById(patch);
    }

    public boolean isOnline(Long agentId) {
        return Boolean.TRUE.equals(redis.hasKey(ONLINE_KEY + agentId));
    }

    @Transactional
    public void endByUser(Long userId, Long sessionId) {
        ChatSession s = sessionMapper.selectById(sessionId);
        if (s == null || !s.getUserId().equals(userId)) throw BizException.notFound("会话不存在");
        // 非人工服务中（AI/WAITING/CLOSED）按转移表均为非法组合
        ConversationTransition.TransitionResult tr = ConversationTransition.find(
                ConversationState.valueOf(s.getStatus()), ConversationEvent.USER_ENDED);
        if (tr == null) throw BizException.conflict("当前不在人工服务中");

        Long agentId = s.getAgentId();
        // 并发守卫：状态可能刚被坐席关闭——条件更新以读到的当前态为前提，抢不到即冲突
        int changed = sessionMapper.update(null, Wrappers.<ChatSession>lambdaUpdate()
                .set(ChatSession::getStatus, tr.target().name())
                .set(ChatSession::getAgentId, null)
                .set(ChatSession::getTransferReason, null)
                .set(ChatSession::getPriority, 0)
                .set(ChatSession::getUnreadForAgent, 0)
                .eq(ChatSession::getId, sessionId)
                .eq(ChatSession::getStatus, s.getStatus()));
        if (changed == 0) {
            throw BizException.conflict("人工服务已结束，请刷新会话状态");
        }

        messageService.append(sessionId, MessageRole.SYSTEM.name(), "用户已结束人工服务，继续由 AI 接待", null, null, null, null);

        frames.toUser(userId, ChatFrame.agentLeft(sessionId, null));

        if (agentId != null) {
            frames.toUser(agentId, ChatFrame.agentLeft(sessionId, "user"));
        }
        notifyQueueChanged();
        log.info("user {} ended agent service on session {}", userId, sessionId);
    }

    @Transactional
    public void close(Long agentId, Long sessionId) {
        ChatSession s = sessionMapper.selectById(sessionId);
        if (s == null) throw BizException.notFound("会话不存在");
        // 目标态与幂等（CLOSED 重复关闭）由转移表给出；写入保持无状态守卫的现状（存量行为映射依据）
        ConversationTransition.TransitionResult tr = ConversationTransition.find(
                ConversationState.valueOf(s.getStatus()), ConversationEvent.SESSION_CLOSED);
        if (tr.outcome() == ConversationTransition.TransitionResult.Outcome.UNCHANGED) {
            return;
        }

        sessionMapper.update(null, Wrappers.<ChatSession>lambdaUpdate()
                .set(ChatSession::getStatus, tr.target().name())
                .set(ChatSession::getTransferReason, null)
                .set(ChatSession::getPriority, 0)
                .eq(ChatSession::getId, sessionId));
        frames.toUser(s.getUserId(), ChatFrame.sessionClosed(sessionId, "agent"));
        notifyQueueChanged();
        log.info("agent {} closed session {}", agentId, sessionId);
    }

    private void notifyQueueChanged() {
        frames.broadcast(ChatFrame.queueChanged(java.time.LocalDateTime.now().toString()));
    }

    private String writeJson(Object o) {
        try { return objectMapper.writeValueAsString(o); } catch (Exception e) { return "{}"; }
    }
}
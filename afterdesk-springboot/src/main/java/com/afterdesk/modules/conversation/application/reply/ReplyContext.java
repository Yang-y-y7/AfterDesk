package com.afterdesk.modules.conversation.application.reply;

import com.afterdesk.modules.conversation.adapter.persistence.ChatMessage;
import com.afterdesk.modules.conversation.domain.port.FrameSinkPort;
import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * 一次回复的输入：会话、用户、用户说的话、历史消息、输出通道。
 * userContent 为「消解后问题」（两路分离 T7.4：落库/审计仍是原文）；
 * rollingSummary 为「此前进展」背景（T7.1，无则 null）；
 * auditLinker 由回复引擎在 reply() 内挂回（agent 实现、conversation 定义——D23 单向合法），
 * 编排层在 AI 答复落库后调用它回填工具审计的 message_id（T5.3，成功/降级两条路径都要调）。
 */
@Data
@Builder
public class ReplyContext {
    private Long sessionId;
    private Long userId;
    private String userContent;
    private List<ChatMessage> history;
    private FrameSinkPort sink;
    private String rollingSummary;
    private ToolAuditLinker auditLinker;
}

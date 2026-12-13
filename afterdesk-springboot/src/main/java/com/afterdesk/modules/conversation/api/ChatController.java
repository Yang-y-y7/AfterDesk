package com.afterdesk.modules.conversation.api;

import com.afterdesk.chat.entity.ChatMessage;
import com.afterdesk.chat.entity.ChatSession;
import com.afterdesk.chat.service.ChatMessageService;
import com.afterdesk.chat.service.ChatSessionService;
import com.afterdesk.chat.service.SessionContextService;
import com.afterdesk.chat.vo.SessionContextVO;
import com.afterdesk.chat.transfer.TransferService;
import com.afterdesk.chat.vo.MessageVO;
import com.afterdesk.chat.vo.SessionVO;
import com.afterdesk.modules.agent.application.IntentLabel;
import com.afterdesk.modules.conversation.domain.ChatFrame;
import com.afterdesk.modules.conversation.domain.port.FrameSinkPort;
import com.afterdesk.common.api.Result;
import com.afterdesk.security.SecurityUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 顾客侧会话接口：建会话、会话列表、历史消息、转人工、结束会话。
 * WebSocket 只负责实时推帧，历史的读写都走这里。
 */
@Tag(name = "会话")
@RestController
@RequestMapping("/api/chat")
@RequiredArgsConstructor
public class ChatController {

    private final ChatSessionService sessionService;
    private final ChatMessageService messageService;
    private final ObjectMapper objectMapper;
    private final TransferService transferService;
    private final SessionContextService sessionContextService;
    private final FrameSinkPort frames;

    /** 新建会话，初始状态是 AI 接待 */
    @Operation(summary = "创建会话")
    @PostMapping("/sessions")
    public Result<SessionVO> create() {
        ChatSession s = sessionService.create(SecurityUtils.userId());
        return Result.ok(SessionVO.of(s));
    }

    /** 我的会话列表，按最近活跃排序 */
    @Operation(summary = "我的会话列表")
    @GetMapping("/sessions")
    public Result<List<SessionVO>> list() {
        return Result.ok(sessionService.listMine(SecurityUtils.userId())
                .stream().map(SessionVO::of).toList());
    }

    /** 会话历史消息，含角色、引用来源等 */
    @Operation(summary = "历史消息")
    @GetMapping("/sessions/{id}/messages")
    public Result<List<MessageVO>> messages(@PathVariable Long id,
                                            @RequestParam(defaultValue = "50") int limit) {
        sessionService.getOwned(SecurityUtils.userId(), id);
        List<ChatMessage> list = messageService.history(id, limit);
        return Result.ok(list.stream().map(m -> MessageVO.of(m, objectMapper)).toList());
    }

    /** 会话上下文：当前订单、工单、排队位置，右侧栏用 */
    @Operation(summary = "会话上下文（客户订单/工单）")
    @GetMapping("/sessions/{id}/context")
    public Result<SessionContextVO> context(@PathVariable Long id) {
        return Result.ok(sessionContextService.forSession(SecurityUtils.userId(), id));
    }

    /** 转人工：置为排队中。D20（ticket #13b）优先级由服务端意图决定——按钮转人工固定按「明确要求人工」90 排队，前端 reasonCode 参数仅为兼容旧调用保留、不再参与计算 */
    @Operation(summary = "转人工")
    @PostMapping("/sessions/{id}/transfer")
    public Result<Map<String, Object>> transfer(@PathVariable Long id,
                                                @RequestParam(defaultValue = "OTHER") String reasonCode,
                                                @RequestParam(required = false) String reason) {
        sessionService.getOwned(SecurityUtils.userId(), id);
        int position = transferService.requestHuman(SecurityUtils.userId(), id,
                reason == null ? "用户主动要求转人工" : reason, IntentLabel.REQUEST_HUMAN);
        return Result.ok(Map.of("position", position));
    }

    /** 删除会话（人工服务中不允许删，避免把坐席打断） */
    @Operation(summary = "删除会话")
    @DeleteMapping("/sessions/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        Long userId = SecurityUtils.userId();
        sessionService.delete(userId, id);
        messageService.deleteBySession(id);
        return Result.ok();
    }

    /** 用户取消排队，状态回到 AI */
    @Operation(summary = "取消转人工")
    @PostMapping("/sessions/{id}/transfer/cancel")
    public Result<Void> cancelTransfer(@PathVariable Long id) {
        transferService.cancelTransfer(SecurityUtils.userId(), id);
        return Result.ok();
    }

    /** 重新开启已结束的会话：状态回到 AI，历史保留 */
    @Operation(summary = "重新开启已结束的会话")
    @PostMapping("/sessions/{id}/reopen")
    public Result<com.afterdesk.chat.entity.ChatSession> reopen(@PathVariable Long id) {
        com.afterdesk.chat.entity.ChatSession s = sessionService.reopen(SecurityUtils.userId(), id);
        frames.toUser(SecurityUtils.userId(), ChatFrame.sessionReopened(id));
        return Result.ok(s);
    }

    /** 用户主动结束人工服务：会话回到 AI，并通知坐席 */
    @Operation(summary = "用户结束人工服务（会话回到 AI）")
    @PostMapping("/sessions/{id}/end-agent")
    public Result<Void> endAgent(@PathVariable Long id) {
        transferService.endByUser(SecurityUtils.userId(), id);
        return Result.ok();
    }

    /** 关闭会话：状态置为已结束，坐席端同步释放 */
    @Operation(summary = "关闭会话")
    @PostMapping("/sessions/{id}/close")
    public Result<Void> close(@PathVariable Long id) {
        sessionService.close(SecurityUtils.userId(), id);
        return Result.ok();
    }
}
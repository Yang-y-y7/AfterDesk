package com.afterdesk.modules.agent.application.approval;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.afterdesk.modules.aftersale.adapter.persistence.AfterSaleTicket;
import com.afterdesk.modules.aftersale.application.TicketService;
import com.afterdesk.modules.agent.adapter.mapper.ChatApprovalMapper;
import com.afterdesk.modules.agent.adapter.persistence.ChatApproval;
import com.afterdesk.modules.agent.api.ApprovalResponse;
import com.afterdesk.modules.agent.application.ApprovalAssembler;
import com.afterdesk.modules.agent.domain.ApprovalStatus;
import com.afterdesk.platform.exception.BizException;
import com.afterdesk.platform.util.Ids;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 审批单管理：创建、查询、确认/拒绝、过期清理。
 * 审批通过才真正执行工具，避免模型擅自退款。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ApprovalService {

    public static final String TOOL_SUBMIT_AFTER_SALE = "submitAfterSaleRequest";
    private static final int EXPIRE_MINUTES = 15;

    private final ChatApprovalMapper approvalMapper;
    private final TicketService ticketService;
    private final ObjectMapper objectMapper;
    private final PlatformTransactionManager transactionManager;

    /** 过期落库的独立事务模板（REQUIRES_NEW）：外层 approve 事务抛冲突回滚时，EXPIRED 状态仍能持久化 */
    private TransactionTemplate requiresNewTx() {
        TransactionTemplate t = new TransactionTemplate(transactionManager);
        t.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return t;
    }

    @Transactional
    public ChatApproval request(Long userId, Long sessionId, String toolName, Map<String, Object> args) {
        ChatApproval a = new ChatApproval();
        a.setApprovalNo(Ids.approval());
        a.setSessionId(sessionId);
        a.setUserId(userId);
        a.setToolName(toolName);
        a.setToolArgs(writeJson(args));
        a.setStatus(ApprovalStatus.PENDING);
        a.setExpireAt(LocalDateTime.now().plusMinutes(EXPIRE_MINUTES));
        approvalMapper.insert(a);
        log.info("approval requested no={} tool={} args={}", a.getApprovalNo(), toolName, args);
        return a;
    }

    @Transactional
    public Map<String, Object> approve(Long userId, String approvalNo) {
        ChatApproval a = requirePending(userId, approvalNo);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("approvalNo", a.getApprovalNo());

        // CAS 占用（ticket #09 / R15）：双击/双端并发确认只有抢到 PENDING 的那个会执行工具，
        // 落败方拿到明确冲突；工具执行与 CAS 在同一事务，工具失败整体回滚（审批单回到 PENDING）
        if (claim(a.getId(), "APPROVE") == 0) {
            throw BizException.conflict("审批单已处理");
        }

        if (TOOL_SUBMIT_AFTER_SALE.equals(a.getToolName())) {
            Map<String, Object> args = readJson(a.getToolArgs());
            String orderNo = (String) args.get("orderNo");
            String type = (String) args.get("type");
            String reason = (String) args.get("reason");
            Object amount = args.get("amount");

            AfterSaleTicket t = ticketService.create(
                    a.getUserId(), a.getSessionId(), orderNo, type.isEmpty() ? "RETURN" : type,
                    reason == null ? "" : reason,
                    amount instanceof Number n ? BigDecimal.valueOf(n.doubleValue()) : BigDecimal.ZERO,
                    "AI");
            result.put("ticketNo", t.getTicketNo());
            result.put("ticketId", t.getId());
            result.put("status", t.getStatus());
        } else {
            throw new BizException("未知的审批动作：" + a.getToolName());
        }

        approveResult(a, result);
        return result;
    }

    @Transactional
    public void reject(Long userId, String approvalNo) {
        ChatApproval a = requirePending(userId, approvalNo);
        // 动作经状态机守卫映射目标态：REJECT → REJECTED。控制器随后推 REJECTED 帧，
        // 落库态必须与帧语义一致（曾错写成 APPROVED，被拒单后续提示退化成「已处理」）
        if (claim(a.getId(), "REJECT") == 0) {
            throw BizException.conflict("审批单已处理");
        }
        approveResult(a, Map.of("reason", "用户取消"));
    }

    public java.util.List<Map<String, Object>> pendingBySession(Long userId, Long sessionId) {
        java.util.List<ChatApproval> rows = approvalMapper.selectList(Wrappers.<ChatApproval>lambdaQuery()
                .eq(ChatApproval::getUserId, userId)
                .eq(ChatApproval::getSessionId, sessionId)
                .eq(ChatApproval::getStatus, ApprovalStatus.PENDING)
                .orderByAsc(ChatApproval::getId));
        java.util.List<Map<String, Object>> out = new java.util.ArrayList<>();
        for (ChatApproval a : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("approvalNo", a.getApprovalNo());
            m.put("tool", a.getToolName());
            m.put("args", readJson(a.getToolArgs()));
            m.put("expireAt", a.getExpireAt() == null ? null : a.getExpireAt().toString());
            out.add(m);
        }
        return out;
    }

    /** 按 userId + approvalNo 取审批单（越权按不存在返回）；api 层走 {@link #findView} */
    private ChatApproval findPending(Long userId, String approvalNo) {
        return approvalMapper.selectOne(Wrappers.<ChatApproval>lambdaQuery()
                .eq(ChatApproval::getApprovalNo, approvalNo)
                .eq(ChatApproval::getUserId, userId));
    }

    /** 审批单对外响应查询（api 层用，R2：不回传持久化实体）；不存在返回 null，由调用方转 404 */
    public ApprovalResponse findView(Long userId, String approvalNo) {
        ChatApproval a = findPending(userId, approvalNo);
        return a == null ? null : ApprovalAssembler.approval(a);
    }

    /**
     * 过期判断前置（ticket #09 / Spec 评审必-1）：EXPIRED 状态的单再点确认必须仍提示
     * 「已过期，请重新发起」——否则修好落库后提示会退化成无指向的「审批单已处理」。
     * 判定过期的单用独立事务（REQUIRES_NEW）落 EXPIRED：外层事务随后抛冲突回滚不影响它。
     */
    private ChatApproval requirePending(Long userId, String approvalNo) {
        ChatApproval a = findPending(userId, approvalNo);
        if (a == null) throw BizException.notFound("审批单不存在");
        if (ApprovalStatus.EXPIRED.equals(a.getStatus())) throw BizException.conflict("审批单已过期，请重新发起");
        if (!ApprovalStatus.PENDING.equals(a.getStatus())) throw BizException.conflict("审批单已处理");
        if (a.getExpireAt().isBefore(LocalDateTime.now())) {
            markExpired(a);
            throw BizException.conflict("审批单已过期，请重新发起");
        }
        return a;
    }

    /** 独立事务落 EXPIRED（CAS 以 PENDING 为前提；被并发 approve 抢走的单静默不写） */
    private void markExpired(ChatApproval a) {
        TransactionTemplate tx = requiresNewTx();
        tx.executeWithoutResult(status -> approvalMapper.update(null, Wrappers.<ChatApproval>lambdaUpdate()
                .set(ChatApproval::getStatus, ApprovalStatus.EXPIRED)
                .set(ChatApproval::getDecidedAt, LocalDateTime.now())
                .set(ChatApproval::getResult, writeJson(Map.of("reason", "已过期")))
                .eq(ChatApproval::getId, a.getId())
                .eq(ChatApproval::getStatus, ApprovalStatus.PENDING)));
    }

    /** CAS 占用：动作经状态机守卫映射目标态（APPROVE/REJECT → APPROVED/REJECTED），抢不到说明并发方已处理 */
    private int claim(Long id, String action) {
        String target = ApprovalStatus.target(action, ApprovalStatus.PENDING);
        return approvalMapper.update(null, Wrappers.<ChatApproval>lambdaUpdate()
                .set(ChatApproval::getStatus, target)
                .set(ChatApproval::getDecidedAt, LocalDateTime.now())
                .eq(ChatApproval::getId, id)
                .eq(ChatApproval::getStatus, ApprovalStatus.PENDING));
    }

    /** CAS 占用后的结果补写：行已在本事务内锁定，无并发窗口 */
    private void approveResult(ChatApproval a, Map<String, Object> result) {
        ChatApproval patch = new ChatApproval();
        patch.setId(a.getId());
        patch.setResult(writeJson(result));
        approvalMapper.updateById(patch);
    }

    private String writeJson(Object o) {
        try {
            return objectMapper.writeValueAsString(o);
        } catch (Exception e) {
            return "{}";
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> readJson(String raw) {
        try {
            return raw == null ? Map.of() : objectMapper.readValue(raw, Map.class);
        } catch (Exception e) {
            return Map.of();
        }
    }
}
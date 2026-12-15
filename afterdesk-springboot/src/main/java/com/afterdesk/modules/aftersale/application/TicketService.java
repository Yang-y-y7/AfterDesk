package com.afterdesk.modules.aftersale.application;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.afterdesk.modules.aftersale.adapter.persistence.AfterSaleTicket;
import com.afterdesk.modules.aftersale.adapter.persistence.AfterSaleTicketLog;
import com.afterdesk.modules.aftersale.adapter.mapper.AfterSaleTicketLogMapper;
import com.afterdesk.modules.aftersale.adapter.mapper.AfterSaleTicketMapper;
import com.afterdesk.modules.aftersale.domain.TicketStatus;
import com.afterdesk.platform.api.ResultCode;
import com.afterdesk.platform.exception.BizException;
import com.afterdesk.platform.util.Ids;
import com.afterdesk.modules.aftersale.application.RefundService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

/**
 * 售后工单：创建、查询、状态机流转、超时关闭。
 * 状态流转规则收敛在 TicketStatus 里，非法跳转直接报错。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TicketService {

    private final AfterSaleTicketMapper ticketMapper;
    private final RefundService refundService;
    private final AfterSaleTicketLogMapper logMapper;
    private final com.afterdesk.modules.trade.application.OrderCommandService orderCommandService;

    /** 我的工单，按创建时间倒序 */
    public List<AfterSaleTicket> listMine(Long userId, int limit) {
        return ticketMapper.selectList(Wrappers.<AfterSaleTicket>lambdaQuery()
                .eq(AfterSaleTicket::getUserId, userId)
                .orderByDesc(AfterSaleTicket::getId)
                .last("limit " + Math.min(limit, 20)));
    }

    /** 按订单号找最近一张工单 */
    public AfterSaleTicket findByOrderNo(Long userId, String orderNo) {
        return ticketMapper.selectOne(Wrappers.<AfterSaleTicket>lambdaQuery()
                .eq(AfterSaleTicket::getUserId, userId)
                .eq(AfterSaleTicket::getOrderNo, orderNo)
                .orderByDesc(AfterSaleTicket::getId)
                .last("limit 1"));
    }

    /** 是否已有处理中的工单（终态 DONE/CLOSED 与已拒绝都不算；REJECTED 不在 TERMINAL 是因为它还能被 CLOSE） */
    public boolean hasActive(Long userId, String orderNo) {
        AfterSaleTicket t = findByOrderNo(userId, orderNo);
        return t != null && !TicketStatus.TERMINAL.contains(t.getStatus())
                && !TicketStatus.REJECTED.equals(t.getStatus());
    }

    /** 按主键取 */
    public AfterSaleTicket findById(Long id) {
        return ticketMapper.selectById(id);
    }

    /** 建单：落库 + 写创建日志，并把订单置为「售后中」 */
    @Transactional
    public AfterSaleTicket create(Long userId, Long sessionId, String orderNo, String type,
                                  String reason, BigDecimal amount, String source) {
        AfterSaleTicket t = new AfterSaleTicket();
        t.setTicketNo(Ids.ticket());
        t.setOrderNo(orderNo);
        t.setUserId(userId);
        t.setSessionId(sessionId);
        t.setType(type);
        // 模型给的原因可能是一整句，按列宽截断，避免 Data too long
        t.setReason(truncate(reason, 60));
        t.setDescription(truncate(reason, 480));
        t.setStatus(TicketStatus.PENDING);
        t.setSource(source);
        t.setAmount(amount);
        t.setVersion(0);
        ticketMapper.insert(t);
        appendLog(t.getId(), null, TicketStatus.PENDING, "CREATE", userId, "USER", "用户确认后提交");

        orderCommandService.markAfterSale(orderNo);
        log.info("ticket created no={} order={} type={}", t.getTicketNo(), orderNo, type);
        return t;
    }

    /** 工单分页列表，拼上退款单展示退款进度 */
    public com.baomidou.mybatisplus.core.metadata.IPage<com.afterdesk.modules.aftersale.application.TicketVO> listWithRefund(
            String status, Integer page, Integer size) {
        com.baomidou.mybatisplus.core.metadata.IPage<AfterSaleTicket> p = listByStatus(status, page, size);
        java.util.List<String> nos = p.getRecords().stream().map(AfterSaleTicket::getTicketNo).toList();
        java.util.Map<String, com.afterdesk.modules.trade.adapter.persistence.RefundRecord> refunds = refundService.byTicketNos(nos);

        com.baomidou.mybatisplus.extension.plugins.pagination.Page<com.afterdesk.modules.aftersale.application.TicketVO> out =
                new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(p.getCurrent(), p.getSize(), p.getTotal());
        out.setRecords(p.getRecords().stream()
                .map(t -> com.afterdesk.modules.aftersale.application.TicketVO.of(t, refunds.get(t.getTicketNo())))
                .toList());
        return out;
    }

    /** 按状态分页查询 */
    public com.baomidou.mybatisplus.core.metadata.IPage<AfterSaleTicket> listByStatus(
            String status, Integer page, Integer size) {
        return ticketMapper.selectPage(com.afterdesk.platform.api.Pages.of(page, size),
                Wrappers.<AfterSaleTicket>lambdaQuery()
                        .eq(status != null && !status.isBlank(), AfterSaleTicket::getStatus, status)
                        .orderByDesc(AfterSaleTicket::getId));
    }

    /** 状态流转：校验合法性、写日志，退款动作会真正执行退款 */
    @Transactional
    public TicketVO transit(Long ticketId, String action, Long operatorId, String role, String remark) {
        AfterSaleTicket t = ticketMapper.selectById(ticketId);
        if (t == null) throw BizException.notFound("工单不存在");
        String to;
        try {
            // 状态机在 TicketStatus 里统一定义，非法流转（比如从 DONE 再退款）直接报错
            to = TicketStatus.target(action, t.getStatus());
        } catch (IllegalStateException e) {
            throw new BizException(ResultCode.CONFLICT, e.getMessage());
        }
        // 并发守卫（ticket #09 / R15）：条件更新以「起始状态」为前提——两坐席同时操作同一工单
        // 只有先到的生效，落败方拿到明确冲突而不是静默覆盖
        int changed = ticketMapper.update(null, Wrappers.<AfterSaleTicket>lambdaUpdate()
                .set(AfterSaleTicket::getStatus, to)
                .eq(AfterSaleTicket::getId, t.getId())
                .eq(AfterSaleTicket::getStatus, t.getStatus()));
        if (changed == 0) {
            throw BizException.conflict("工单状态刚被其他操作变更，请刷新后重试");
        }
        appendLog(t.getId(), t.getStatus(), to, action, operatorId, role, remark);

        // 审批通过后执行退款：退款成功会联动订单状态和库存
        if ("REFUND".equals(action)) {
            AfterSaleTicket current = ticketMapper.selectById(ticketId);
            refundService.refund(current);
        }

        // 工单被拒或关闭要还原订单状态，否则订单永远停在「售后中」
        if (TicketStatus.REJECTED.equals(to) || TicketStatus.CLOSED.equals(to)) {
            orderCommandService.restoreAfterSale(t.getOrderNo());
        }
        // 票 07：流转响应改走 VO（D12）——前端 await 后仅刷新列表，不消费响应体（已实证）
        AfterSaleTicket updated = ticketMapper.selectById(ticketId);
        return TicketVO.of(updated, refundService.byTicket(updated.getTicketNo()));
    }

    /** 超时未处理的待审工单自动关闭，并还原订单状态 */
    @Transactional
    public int expirePending(int timeoutMinutes) {
        java.time.LocalDateTime deadline = java.time.LocalDateTime.now().minusMinutes(Math.max(1, timeoutMinutes));
        java.util.List<AfterSaleTicket> stale = ticketMapper.selectList(
                Wrappers.<AfterSaleTicket>lambdaQuery()
                        .eq(AfterSaleTicket::getStatus, TicketStatus.PENDING)
                        .lt(AfterSaleTicket::getCreatedAt, deadline)
                        .orderByAsc(AfterSaleTicket::getId)
                        .last("limit 100"));
        int n = 0;
        for (AfterSaleTicket s : stale) {
            try {
                transit(s.getId(), "CLOSE", 0L, "SYSTEM",
                        "超过 " + timeoutMinutes + " 分钟未处理，系统自动关闭");
                n++;
            } catch (Exception e) {
                log.warn("expire ticket {} failed: {}", s.getTicketNo(), e.getMessage());
            }
        }
        if (n > 0) {
            log.info("expired {} pending tickets (timeout={}m)", n, timeoutMinutes);
        }
        return n;
    }

    private static String truncate(String text, int max) {
        if (text == null) return null;
        return text.length() <= max ? text : text.substring(0, max);
    }

    /** 写一条流转日志，审计和排障用 */
    public void appendLog(Long ticketId, String from, String to, String action,
                          Long operatorId, String role, String remark) {
        AfterSaleTicketLog l = new AfterSaleTicketLog();
        l.setTicketId(ticketId);
        l.setFromStatus(from);
        l.setToStatus(to);
        l.setAction(action);
        l.setOperatorId(operatorId);
        l.setOperatorRole(role);
        l.setRemark(remark);
        logMapper.insert(l);
    }

    /** 工单流转日志，按 id 升序（工作台侧展示用；T2.5 自 WorkbenchController 直连查询收编；票 07 返回 VO） */
    public List<TicketLogVO> logs(Long ticketId) {
        return logMapper.selectList(com.baomidou.mybatisplus.core.toolkit.Wrappers.<AfterSaleTicketLog>lambdaQuery()
                .eq(AfterSaleTicketLog::getTicketId, ticketId)
                .orderByAsc(AfterSaleTicketLog::getId))
                .stream().map(TicketLogVO::of).toList();
    }
}
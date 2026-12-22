package com.afterdesk.modules.aftersale.application;

import com.afterdesk.modules.aftersale.adapter.persistence.AfterSaleTicket;
import com.afterdesk.modules.aftersale.adapter.persistence.AfterSaleTicketLog;
import com.afterdesk.modules.aftersale.api.TicketLogResponse;
import com.afterdesk.modules.aftersale.api.TicketResponse;
import com.afterdesk.modules.trade.adapter.persistence.RefundRecord;

/**
 * 售后实体→响应装配（票 08）：api 响应不持有持久化实体（R2），跨域退款记录的读取与映射留在本层。
 * 无状态静态工具类，供 application 内服务调用。
 */
public final class AftersaleAssembler {

    private AftersaleAssembler() {
    }

    /**
     * 工单实体拼退款记录转响应；退款记录可空，字段对齐原 TicketVO.of 的语义。
     *
     * @param t 工单持久化实体
     * @param r 退款记录，可为 null
     * @return 工作台展示用工单响应
     */
    public static TicketResponse ticket(AfterSaleTicket t, RefundRecord r) {
        TicketResponse.TicketResponseBuilder b = TicketResponse.builder()
                .id(t.getId())
                .ticketNo(t.getTicketNo())
                .orderNo(t.getOrderNo())
                .type(t.getType())
                .reason(t.getReason())
                .status(t.getStatus())
                .amount(t.getAmount())
                .createdAt(t.getCreatedAt());
        if (r != null) {
            b.refundNo(r.getRefundNo())
                    .refundStatus(r.getStatus())
                    .refundChannel(r.getChannel())
                    .refundAmount(r.getAmount())
                    .refundedAt(r.getRefundedAt());
        }
        return b.build();
    }

    /**
     * 工单日志实体转响应，字段与原 TicketLogVO.of 逐一对齐。
     *
     * @param l 工单日志持久化实体
     * @return 工单日志响应
     */
    public static TicketLogResponse ticketLog(AfterSaleTicketLog l) {
        return TicketLogResponse.builder()
                .id(l.getId())
                .ticketId(l.getTicketId())
                .fromStatus(l.getFromStatus())
                .toStatus(l.getToStatus())
                .action(l.getAction())
                .operatorId(l.getOperatorId())
                .operatorRole(l.getOperatorRole())
                .remark(l.getRemark())
                .createdAt(l.getCreatedAt())
                .build();
    }
}

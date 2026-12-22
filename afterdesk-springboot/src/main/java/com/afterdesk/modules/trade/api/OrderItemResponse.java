package com.afterdesk.modules.trade.api;

import java.math.BigDecimal;

/**
 * 订单明细响应（票 07b）：订单项实体的纯标量投影，字段名与 JSON 键对齐旧实体序列化结果。
 */
public record OrderItemResponse(Long id, Long orderId, String orderNo, Long productId, String productName,
                                String productCover, BigDecimal unitPrice, Integer quantity, Integer returnDays,
                                BigDecimal amount) {
}

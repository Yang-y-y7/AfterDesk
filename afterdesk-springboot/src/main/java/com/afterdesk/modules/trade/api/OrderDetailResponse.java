package com.afterdesk.modules.trade.api;

import java.util.List;

/**
 * 订单详情响应（票 07b）：从 OrderCommandService 内部嵌套 record 提为 api 顶层响应，
 * 主单/明细/物流分别为纯响应类型，不含任何持久化实体。
 */
public record OrderDetailResponse(OrderResponse order, List<OrderItemResponse> items,
                                  LogisticsTraceResponse logistics, String statusName) {
}

package com.afterdesk.modules.trade.api;

import java.math.BigDecimal;

/**
 * 购物车行响应（票 07b）：从 CartService 内部嵌套 record 提为 api 顶层响应，
 * 字段名与 JSON 键保持原 CartService.CartLine 不变，纯数据不含持久化实体。
 */
public record CartLineResponse(Long id, Long productId, String name, String subtitle, BigDecimal price,
                               Integer stock, int quantity, boolean selected, BigDecimal amount, int returnDays) {
}

package com.afterdesk.modules.trade.api;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 加入购物车请求（票 07b）：字段与校验注解保持原 CartAddRequest 不变。
 */
@Data
public class CartAddRequest {
    @NotNull
    private Long productId;
    @Min(1)
    private int quantity = 1;
}

package com.afterdesk.modules.trade.api;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/**
 * 下单请求（票 07b）：字段、校验注解与嵌套 Line 结构保持原 OrderCreateRequest 不变。
 */
@Data
public class OrderCreateRequest {
    @NotNull
    private Long addressId;
    private String remark;

    private List<Line> items;

    @Data
    public static class Line {
        private Long productId;
        private int quantity;
    }
}

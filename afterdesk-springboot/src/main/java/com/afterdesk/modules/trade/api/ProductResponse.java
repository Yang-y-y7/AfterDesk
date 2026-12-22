package com.afterdesk.modules.trade.api;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 商品响应（票 07a）：api 层直接持有对外字段，字段名与 JSON 键保持原 ProductVO 不变，
 * 纯数据不含持久化实体（R2）。
 */
@Data
@Builder
public class ProductResponse {

    private Long id;
    private Long categoryId;
    private String name;
    private String subtitle;
    private String description;
    private String coverUrl;
    private String gallery;
    private BigDecimal price;
    private BigDecimal originalPrice;
    private Integer stock;
    private Integer returnDays;
    private Integer status;
    private Integer deleted;
}

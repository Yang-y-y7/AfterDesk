package com.afterdesk.modules.trade.application;

import com.afterdesk.modules.trade.adapter.persistence.Product;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 商品对外视图（D12）：api 层经它读取商品字段，不触碰 adapter 持久化实体（R2）。
 * 字段与 {@link Product} 逐一对齐（含逻辑删标记 deleted），保证迁移前后接口 JSON 逐字段一致。
 */
@Data
public class ProductVO {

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

    /** 实体 → 视图映射 */
    public static ProductVO of(Product p) {
        ProductVO vo = new ProductVO();
        vo.setId(p.getId());
        vo.setCategoryId(p.getCategoryId());
        vo.setName(p.getName());
        vo.setSubtitle(p.getSubtitle());
        vo.setDescription(p.getDescription());
        vo.setCoverUrl(p.getCoverUrl());
        vo.setGallery(p.getGallery());
        vo.setPrice(p.getPrice());
        vo.setOriginalPrice(p.getOriginalPrice());
        vo.setStock(p.getStock());
        vo.setReturnDays(p.getReturnDays());
        vo.setStatus(p.getStatus());
        vo.setDeleted(p.getDeleted());
        return vo;
    }
}

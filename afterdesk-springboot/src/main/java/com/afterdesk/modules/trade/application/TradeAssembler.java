package com.afterdesk.modules.trade.application;

import com.afterdesk.modules.trade.adapter.persistence.Category;
import com.afterdesk.modules.trade.adapter.persistence.Product;
import com.afterdesk.modules.trade.api.CategoryResponse;
import com.afterdesk.modules.trade.api.ProductResponse;

/**
 * 交易域实体→响应装配（票 07a 基座）：api 响应不持有持久化实体（R2），
 * 映射集中在本无状态工具类；只做单实体到单响应，不承担编排。
 */
public final class TradeAssembler {

    private TradeAssembler() {
    }

    /**
     * 商品实体转响应，字段与原 ProductVO.of 逐一对齐（含逻辑删标记 deleted）。
     *
     * @param p 商品持久化实体
     * @return 商品响应
     */
    public static ProductResponse product(Product p) {
        return ProductResponse.builder()
                .id(p.getId())
                .categoryId(p.getCategoryId())
                .name(p.getName())
                .subtitle(p.getSubtitle())
                .description(p.getDescription())
                .coverUrl(p.getCoverUrl())
                .gallery(p.getGallery())
                .price(p.getPrice())
                .originalPrice(p.getOriginalPrice())
                .stock(p.getStock())
                .returnDays(p.getReturnDays())
                .status(p.getStatus())
                .deleted(p.getDeleted())
                .build();
    }

    /**
     * 分类实体转响应，字段与原 CategoryVO.of 逐一对齐（含逻辑删标记 deleted）。
     *
     * @param c 分类持久化实体
     * @return 分类响应
     */
    public static CategoryResponse category(Category c) {
        return CategoryResponse.builder()
                .id(c.getId())
                .name(c.getName())
                .parentId(c.getParentId())
                .sort(c.getSort())
                .deleted(c.getDeleted())
                .build();
    }
}

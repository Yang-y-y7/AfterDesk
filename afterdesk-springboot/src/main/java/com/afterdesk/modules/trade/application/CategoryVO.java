package com.afterdesk.modules.trade.application;

import com.afterdesk.modules.trade.adapter.persistence.Category;
import lombok.Data;

/**
 * 分类对外视图（D12）：api 层经它读取分类字段，不触碰 adapter 持久化实体（R2）。
 * 字段与 {@link Category} 逐一对齐（含逻辑删标记 deleted），保证迁移前后接口 JSON 逐字段一致；
 * 消费方为批次 3 的 MallController.categories（本批先行产出）。
 */
@Data
public class CategoryVO {

    private Long id;
    private String name;
    private Long parentId;
    private Integer sort;
    private Integer deleted;

    /** 实体 → 视图映射 */
    public static CategoryVO of(Category c) {
        CategoryVO vo = new CategoryVO();
        vo.setId(c.getId());
        vo.setName(c.getName());
        vo.setParentId(c.getParentId());
        vo.setSort(c.getSort());
        vo.setDeleted(c.getDeleted());
        return vo;
    }
}

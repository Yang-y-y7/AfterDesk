package com.afterdesk.modules.trade.api;

import lombok.Builder;
import lombok.Data;

/**
 * 分类响应（票 07a）：api 层直接持有对外字段，字段名与 JSON 键与迁移前保持一致，
 * 纯数据不含持久化实体（R2）。
 */
@Data
@Builder
public class CategoryResponse {

    private Long id;
    private String name;
    private Long parentId;
    private Integer sort;
    private Integer deleted;
}

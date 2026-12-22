package com.afterdesk.modules.knowledge.api;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 解析失败记录响应（票 06）：api 层直接持有对外字段，字段名与 JSON 键保持原 KbIngestFailureVO 不变，
 * 纯数据不含持久化实体（R2）。
 */
@Data
public class KbIngestFailureResponse {

    private Long id;
    private Long documentId;
    private String documentTitle;
    private String error;
    private Integer attempts;
    private Integer resolved;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}

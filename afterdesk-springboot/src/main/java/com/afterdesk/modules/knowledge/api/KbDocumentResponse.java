package com.afterdesk.modules.knowledge.api;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 知识文档响应（票 06）：api 层直接持有对外字段，字段名与 JSON 键保持原 KbDocumentVO 不变，
 * 纯数据不含持久化实体（R2）。
 */
@Data
public class KbDocumentResponse {

    private Long id;
    private String title;
    private String category;
    private String sourceType;
    private String fileUrl;
    private String ossUrl;
    private String fileName;
    private String fileHash;
    private LocalDate effectiveFrom;
    private LocalDate effectiveTo;
    private String status;
    private Integer chunkCount;
    private String parseError;
    private Long createdBy;
    private Integer deleted;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}

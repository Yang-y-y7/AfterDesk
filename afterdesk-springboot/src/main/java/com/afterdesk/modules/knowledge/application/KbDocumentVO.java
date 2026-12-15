package com.afterdesk.modules.knowledge.application;

import com.afterdesk.modules.knowledge.adapter.persistence.KbDocument;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 知识文档对外视图（D12）：api 层经它读取文档字段，不触碰 adapter 持久化实体（R2）。
 * 字段与 {@link KbDocument} 逐一对齐（含逻辑删标记 deleted），保证迁移前后接口 JSON 逐字段一致。
 */
@Data
public class KbDocumentVO {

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

    /** 实体 → 视图映射 */
    public static KbDocumentVO of(KbDocument d) {
        KbDocumentVO vo = new KbDocumentVO();
        vo.setId(d.getId());
        vo.setTitle(d.getTitle());
        vo.setCategory(d.getCategory());
        vo.setSourceType(d.getSourceType());
        vo.setFileUrl(d.getFileUrl());
        vo.setOssUrl(d.getOssUrl());
        vo.setFileName(d.getFileName());
        vo.setFileHash(d.getFileHash());
        vo.setEffectiveFrom(d.getEffectiveFrom());
        vo.setEffectiveTo(d.getEffectiveTo());
        vo.setStatus(d.getStatus());
        vo.setChunkCount(d.getChunkCount());
        vo.setParseError(d.getParseError());
        vo.setCreatedBy(d.getCreatedBy());
        vo.setDeleted(d.getDeleted());
        vo.setCreatedAt(d.getCreatedAt());
        vo.setUpdatedAt(d.getUpdatedAt());
        return vo;
    }
}

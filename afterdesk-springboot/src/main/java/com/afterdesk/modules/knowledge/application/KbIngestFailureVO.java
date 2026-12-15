package com.afterdesk.modules.knowledge.application;

import com.afterdesk.modules.knowledge.adapter.persistence.KbIngestFailure;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 解析失败记录对外视图（D12）：api 层经它读取失败记录字段，不触碰 adapter 持久化实体（R2）。
 * 字段与 {@link KbIngestFailure} 逐一对齐，保证迁移前后接口 JSON 逐字段一致。
 */
@Data
public class KbIngestFailureVO {

    private Long id;
    private Long documentId;
    private String documentTitle;
    private String error;
    private Integer attempts;
    private Integer resolved;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    /** 实体 → 视图映射 */
    public static KbIngestFailureVO of(KbIngestFailure f) {
        KbIngestFailureVO vo = new KbIngestFailureVO();
        vo.setId(f.getId());
        vo.setDocumentId(f.getDocumentId());
        vo.setDocumentTitle(f.getDocumentTitle());
        vo.setError(f.getError());
        vo.setAttempts(f.getAttempts());
        vo.setResolved(f.getResolved());
        vo.setCreatedAt(f.getCreatedAt());
        vo.setUpdatedAt(f.getUpdatedAt());
        return vo;
    }
}

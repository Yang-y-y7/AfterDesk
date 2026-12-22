package com.afterdesk.modules.knowledge.application;

import com.afterdesk.modules.knowledge.adapter.persistence.KbDocument;
import com.afterdesk.modules.knowledge.adapter.persistence.KbIngestFailure;
import com.afterdesk.modules.knowledge.adapter.persistence.LowConfidenceQuestion;
import com.afterdesk.modules.knowledge.api.KbDocumentResponse;
import com.afterdesk.modules.knowledge.api.KbIngestFailureResponse;
import com.afterdesk.modules.knowledge.api.LowConfidenceQuestionResponse;

/**
 * 知识库实体→响应装配（票 06）：api 响应不持有持久化实体（R2），
 * 映射集中在本无状态工具类，字段与原各 VO 的 of(...) 逐一对齐。
 */
public final class KnowledgeAssembler {

    private KnowledgeAssembler() {
    }

    /**
     * 文档实体转响应，含逻辑删标记 deleted，保证接口 JSON 与旧视图一致。
     *
     * @param d 文档持久化实体
     * @return 文档响应
     */
    public static KbDocumentResponse document(KbDocument d) {
        KbDocumentResponse r = new KbDocumentResponse();
        r.setId(d.getId());
        r.setTitle(d.getTitle());
        r.setCategory(d.getCategory());
        r.setSourceType(d.getSourceType());
        r.setFileUrl(d.getFileUrl());
        r.setOssUrl(d.getOssUrl());
        r.setFileName(d.getFileName());
        r.setFileHash(d.getFileHash());
        r.setEffectiveFrom(d.getEffectiveFrom());
        r.setEffectiveTo(d.getEffectiveTo());
        r.setStatus(d.getStatus());
        r.setChunkCount(d.getChunkCount());
        r.setParseError(d.getParseError());
        r.setCreatedBy(d.getCreatedBy());
        r.setDeleted(d.getDeleted());
        r.setCreatedAt(d.getCreatedAt());
        r.setUpdatedAt(d.getUpdatedAt());
        return r;
    }

    /**
     * 解析失败实体转响应。
     *
     * @param f 失败记录持久化实体
     * @return 解析失败响应
     */
    public static KbIngestFailureResponse failure(KbIngestFailure f) {
        KbIngestFailureResponse r = new KbIngestFailureResponse();
        r.setId(f.getId());
        r.setDocumentId(f.getDocumentId());
        r.setDocumentTitle(f.getDocumentTitle());
        r.setError(f.getError());
        r.setAttempts(f.getAttempts());
        r.setResolved(f.getResolved());
        r.setCreatedAt(f.getCreatedAt());
        r.setUpdatedAt(f.getUpdatedAt());
        return r;
    }

    /**
     * 低置信问题实体转审核响应，只暴露审核面板需要的字段。
     *
     * @param e 池表持久化实体
     * @return 低置信问题审核响应
     */
    public static LowConfidenceQuestionResponse lowConfidenceQuestion(LowConfidenceQuestion e) {
        LowConfidenceQuestionResponse r = new LowConfidenceQuestionResponse();
        r.setId(e.getId());
        r.setQuestion(e.getQuestion());
        r.setSignalKind(e.getSignalKind());
        r.setTopScore(e.getTopScore());
        r.setSeenCount(e.getSeenCount());
        r.setStatus(e.getStatus());
        r.setLastSeenAt(e.getLastSeenAt());
        r.setDocId(e.getDocId());
        r.setReviewedBy(e.getReviewedBy());
        r.setReviewedAt(e.getReviewedAt());
        r.setSnapshot(e.getSnapshot());
        r.setCreatedAt(e.getCreatedAt());
        return r;
    }
}

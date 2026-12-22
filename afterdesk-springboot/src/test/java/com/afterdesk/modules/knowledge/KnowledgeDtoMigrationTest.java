package com.afterdesk.modules.knowledge;

import com.afterdesk.modules.knowledge.adapter.persistence.KbDocument;
import com.afterdesk.modules.knowledge.adapter.persistence.KbIngestFailure;
import com.afterdesk.modules.knowledge.adapter.persistence.LowConfidenceQuestion;
import com.afterdesk.modules.knowledge.api.KbDocumentResponse;
import com.afterdesk.modules.knowledge.api.KbIngestFailureResponse;
import com.afterdesk.modules.knowledge.api.LowConfidenceQuestionResponse;
import com.afterdesk.modules.knowledge.application.KnowledgeAssembler;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * knowledge 响应迁 api 改名（票 06）：文档、摄取失败、低置信问题实体映射逐字段对齐。
 */
class KnowledgeDtoMigrationTest {

    @Test
    void assemblerMapsDocumentEntityToResponse() {
        LocalDate effectiveFrom = LocalDate.of(2026, 1, 1);
        LocalDate effectiveTo = LocalDate.of(2026, 12, 31);
        LocalDateTime createdAt = LocalDateTime.of(2026, 12, 22, 10, 0);
        LocalDateTime updatedAt = LocalDateTime.of(2026, 12, 22, 11, 0);
        KbDocument doc = new KbDocument();
        doc.setId(1L);
        doc.setTitle("退换货政策");
        doc.setCategory("售后");
        doc.setSourceType("UPLOAD");
        doc.setFileUrl("file:/tmp/policy.md");
        doc.setOssUrl("https://oss/policy.md");
        doc.setFileName("policy.md");
        doc.setFileHash("abc123");
        doc.setEffectiveFrom(effectiveFrom);
        doc.setEffectiveTo(effectiveTo);
        doc.setStatus("READY");
        doc.setChunkCount(5);
        doc.setParseError("none");
        doc.setCreatedBy(7L);
        doc.setDeleted(0);
        doc.setCreatedAt(createdAt);
        doc.setUpdatedAt(updatedAt);

        KbDocumentResponse response = KnowledgeAssembler.document(doc);

        assertThat(response.getId()).isEqualTo(1L);
        assertThat(response.getTitle()).isEqualTo("退换货政策");
        assertThat(response.getCategory()).isEqualTo("售后");
        assertThat(response.getSourceType()).isEqualTo("UPLOAD");
        assertThat(response.getFileUrl()).isEqualTo("file:/tmp/policy.md");
        assertThat(response.getOssUrl()).isEqualTo("https://oss/policy.md");
        assertThat(response.getFileName()).isEqualTo("policy.md");
        assertThat(response.getFileHash()).isEqualTo("abc123");
        assertThat(response.getEffectiveFrom()).isEqualTo(effectiveFrom);
        assertThat(response.getEffectiveTo()).isEqualTo(effectiveTo);
        assertThat(response.getStatus()).isEqualTo("READY");
        assertThat(response.getChunkCount()).isEqualTo(5);
        assertThat(response.getParseError()).isEqualTo("none");
        assertThat(response.getCreatedBy()).isEqualTo(7L);
        assertThat(response.getDeleted()).isZero();
        assertThat(response.getCreatedAt()).isEqualTo(createdAt);
        assertThat(response.getUpdatedAt()).isEqualTo(updatedAt);
    }

    @Test
    void assemblerMapsIngestFailureEntityToResponse() {
        LocalDateTime createdAt = LocalDateTime.of(2026, 12, 22, 10, 0);
        LocalDateTime updatedAt = LocalDateTime.of(2026, 12, 22, 10, 5);
        KbIngestFailure failure = new KbIngestFailure();
        failure.setId(2L);
        failure.setDocumentId(1L);
        failure.setDocumentTitle("退换货政策");
        failure.setError("解析失败");
        failure.setAttempts(3);
        failure.setResolved(0);
        failure.setCreatedAt(createdAt);
        failure.setUpdatedAt(updatedAt);

        KbIngestFailureResponse response = KnowledgeAssembler.failure(failure);

        assertThat(response.getId()).isEqualTo(2L);
        assertThat(response.getDocumentId()).isEqualTo(1L);
        assertThat(response.getDocumentTitle()).isEqualTo("退换货政策");
        assertThat(response.getError()).isEqualTo("解析失败");
        assertThat(response.getAttempts()).isEqualTo(3);
        assertThat(response.getResolved()).isZero();
        assertThat(response.getCreatedAt()).isEqualTo(createdAt);
        assertThat(response.getUpdatedAt()).isEqualTo(updatedAt);
    }

    @Test
    void assemblerMapsLowConfidenceQuestionEntityToResponse() {
        LocalDateTime lastSeenAt = LocalDateTime.of(2026, 12, 22, 12, 0);
        LocalDateTime reviewedAt = LocalDateTime.of(2026, 12, 22, 12, 5);
        LocalDateTime createdAt = LocalDateTime.of(2026, 12, 21, 9, 0);
        LowConfidenceQuestion question = new LowConfidenceQuestion();
        question.setId(3L);
        question.setQuestion("行李破损怎么赔");
        question.setSignalKind("WEAK_EVIDENCE");
        question.setTopScore(0.42);
        question.setSeenCount(4);
        question.setStatus("APPROVED");
        question.setLastSeenAt(lastSeenAt);
        question.setDocId(9L);
        question.setReviewedBy(100L);
        question.setReviewedAt(reviewedAt);
        question.setSnapshot("1. 行李赔偿条款");
        question.setCreatedAt(createdAt);

        LowConfidenceQuestionResponse response = KnowledgeAssembler.lowConfidenceQuestion(question);

        assertThat(response.getId()).isEqualTo(3L);
        assertThat(response.getQuestion()).isEqualTo("行李破损怎么赔");
        assertThat(response.getSignalKind()).isEqualTo("WEAK_EVIDENCE");
        assertThat(response.getTopScore()).isEqualTo(0.42);
        assertThat(response.getSeenCount()).isEqualTo(4);
        assertThat(response.getStatus()).isEqualTo("APPROVED");
        assertThat(response.getLastSeenAt()).isEqualTo(lastSeenAt);
        assertThat(response.getDocId()).isEqualTo(9L);
        assertThat(response.getReviewedBy()).isEqualTo(100L);
        assertThat(response.getReviewedAt()).isEqualTo(reviewedAt);
        assertThat(response.getSnapshot()).isEqualTo("1. 行李赔偿条款");
        assertThat(response.getCreatedAt()).isEqualTo(createdAt);
    }
}

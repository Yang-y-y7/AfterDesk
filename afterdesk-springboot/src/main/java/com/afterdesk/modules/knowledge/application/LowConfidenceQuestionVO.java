package com.afterdesk.modules.knowledge.application;

import com.afterdesk.modules.knowledge.adapter.persistence.LowConfidenceQuestion;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 低置信问题的审核视图（ticket #14）：application 层把持久化实体转成对外字段，
 * 让 api 层不触碰 adapter（R2），同时不外泄 userId/sessionId/debug 等排障内部字段。
 * 字段名与前端审核面板（LowConfidencePanel.vue）一致。
 */
@Data
public class LowConfidenceQuestionVO {
    private Long id;
    /** 用户原话 */
    private String question;
    /** 信号说明：WEAK_EVIDENCE（低于阈值）/ NO_HIT（无召回） */
    private String signalKind;
    /** 命中证据的最高分 */
    private Double topScore;
    /** 同一问题重复出现的次数 */
    private Integer seenCount;
    /** PENDING/APPROVED/REJECTED */
    private String status;
    private LocalDateTime lastSeenAt;
    /** 审核通过后生成的知识文档 id */
    private Long docId;
    private Long reviewedBy;
    private LocalDateTime reviewedAt;
    /** 命中条款快照，审核人不用重新检索 */
    private String snapshot;
    private LocalDateTime createdAt;

    /**
     * 实体 → 审核视图的字段映射。
     *
     * @param e 池表持久化实体
     * @return 只含审核面板所需字段的视图对象
     */
    public static LowConfidenceQuestionVO of(LowConfidenceQuestion e) {
        LowConfidenceQuestionVO vo = new LowConfidenceQuestionVO();
        vo.setId(e.getId());
        vo.setQuestion(e.getQuestion());
        vo.setSignalKind(e.getSignalKind());
        vo.setTopScore(e.getTopScore());
        vo.setSeenCount(e.getSeenCount());
        vo.setStatus(e.getStatus());
        vo.setLastSeenAt(e.getLastSeenAt());
        vo.setDocId(e.getDocId());
        vo.setReviewedBy(e.getReviewedBy());
        vo.setReviewedAt(e.getReviewedAt());
        vo.setSnapshot(e.getSnapshot());
        vo.setCreatedAt(e.getCreatedAt());
        return vo;
    }
}

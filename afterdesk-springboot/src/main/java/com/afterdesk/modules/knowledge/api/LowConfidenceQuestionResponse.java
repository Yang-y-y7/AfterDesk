package com.afterdesk.modules.knowledge.api;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 低置信问题的审核响应（票 06）：只含审核面板所需字段，不外泄 userId/sessionId/debug 等内部字段；
 * 字段名与前端审核面板（LowConfidencePanel.vue）保持一致。
 */
@Data
public class LowConfidenceQuestionResponse {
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
}

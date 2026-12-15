package com.afterdesk.modules.knowledge.adapter.persistence;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 低置信问题池（ticket #14 / PRD T9）：知识库弱证据问题落池 → 人工审核 → 生成知识文档回写，
 * 让知识库越用越准。status: PENDING/APPROVED/REJECTED。
 * 放 adapter/persistence：@TableName 是 MyBatis-Plus 注解，domain 层须保持无框架依赖（R1）。
 */
@Data
@TableName("low_confidence_question")
public class LowConfidenceQuestion {
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 用户原话（审核人据此判断要不要补知识） */
    private String question;
    private Long userId;
    private Long sessionId;
    /** 信号来源：KNOWLEDGE_TOOL（知识档检索工具弱证据） */
    private String source;
    /** 命中证据的最高分（低于 score-threshold 即弱证据） */
    private Double topScore;
    /** 信号说明：WEAK_EVIDENCE（低于阈值）/ NO_HIT（无召回） */
    private String signalKind;
    /** 检索调试串（阈值、召回数等），排障用 */
    private String debug;
    /** 命中条款快照（前 3 条的标题与摘要），审核时不用重新检索 */
    private String snapshot;
    private String status;
    /** 同一问题重复出现的次数：去重落池，重复只累加计数 */
    private Integer seenCount;
    private LocalDateTime lastSeenAt;
    /** 审核通过后生成的知识文档 id（走既有摄取管道） */
    private Long docId;
    private Long reviewedBy;
    private LocalDateTime reviewedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}

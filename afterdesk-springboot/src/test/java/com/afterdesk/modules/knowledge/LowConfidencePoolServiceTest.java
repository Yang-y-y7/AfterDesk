package com.afterdesk.modules.knowledge;

import com.afterdesk.platform.exception.BizException;
import com.afterdesk.modules.knowledge.application.KbService;
import com.afterdesk.modules.knowledge.adapter.mapper.LowConfidenceQuestionMapper;
import com.afterdesk.modules.knowledge.adapter.persistence.LowConfidenceQuestion;
import com.afterdesk.modules.knowledge.api.KbUploadResponse;
import com.afterdesk.modules.knowledge.api.LowConfidenceQuestionResponse;
import com.afterdesk.modules.knowledge.application.LowConfidencePoolService;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 低置信池闭环服务单测（ticket #14）：去重落池、审核通过走摄取管道、拒绝、重复审核拒绝。
 * Mapper 与 KbService 全部 Mockito 桩化，不起 Spring 上下文。
 */
class LowConfidencePoolServiceTest {

    private final LowConfidenceQuestionMapper poolMapper = Mockito.mock(LowConfidenceQuestionMapper.class);
    private final KbService kbService = Mockito.mock(KbService.class);
    private final LowConfidencePoolService service = new LowConfidencePoolService(poolMapper, kbService);

    @Test
    void recordDeduplicatesByPendingQuestion() {
        LowConfidenceQuestion existing = new LowConfidenceQuestion();
        existing.setId(7L);
        existing.setQuestion("行李破损怎么赔");
        existing.setStatus("PENDING");
        existing.setSeenCount(3);
        when(poolMapper.selectOne(any())).thenReturn(existing);

        service.record(1L, 2L, "KNOWLEDGE_TOOL", "行李破损怎么赔",
                0.42, "WEAK_EVIDENCE", "topScore=0.42", null);

        // 不新建行，只累加计数与最近出现时间
        Mockito.verify(poolMapper, Mockito.never()).insert(Mockito.<LowConfidenceQuestion>any());
        Mockito.verify(poolMapper, Mockito.times(1)).updateById(Mockito.<LowConfidenceQuestion>argThat(p ->
                p.getId().equals(7L) && p.getSeenCount() == 4 && p.getLastSeenAt() != null));
    }

    @Test
    void recordInsertsNewPendingRowWhenAbsent() {
        when(poolMapper.selectOne(any())).thenReturn(null);

        service.record(1L, 2L, "KNOWLEDGE_TOOL", "发票怎么开",
                0.0, "NO_HIT", "召回为空", null);

        Mockito.verify(poolMapper, Mockito.times(1)).insert(Mockito.<LowConfidenceQuestion>argThat(q ->
                "PENDING".equals(q.getStatus())
                        && q.getSeenCount() == 1
                        && "NO_HIT".equals(q.getSignalKind())
                        && q.getTopScore() != null && q.getTopScore() == 0.0));
    }

    @Test
    void approveGeneratesDocThroughIngestPipelineAndMarksApproved() throws Exception {
        LowConfidenceQuestion q = new LowConfidenceQuestion();
        q.setId(9L);
        q.setQuestion("行李破损怎么赔");
        q.setStatus("PENDING");
        q.setSource("KNOWLEDGE_TOOL");
        q.setSeenCount(2);
        q.setTopScore(0.42);
        when(poolMapper.selectById(9L)).thenReturn(q);
        when(kbService.uploadText(anyString(), anyString(), any(), anyString()))
                .thenReturn(new KbUploadResponse(55L, "[低置信补充] 行李破损怎么赔.md", false));

        LowConfidenceQuestionResponse out = service.approve(9L, 100L);

        // 文档走既有摄取管道生成，docId 回写池行
        verify(kbService, times(1)).uploadText(Mockito.contains("行李破损怎么赔"),
                Mockito.eq(LowConfidencePoolService.REVIEW_CATEGORY), Mockito.eq(100L), Mockito.contains("待补充的标准答案"));
        assertThat(out.getStatus()).isEqualTo("APPROVED");
        assertThat(out.getDocId()).isEqualTo(55L);
        assertThat(out.getReviewedBy()).isEqualTo(100L);
    }

    @Test
    void approveRejectsAlreadyReviewedRow() {
        LowConfidenceQuestion q = new LowConfidenceQuestion();
        q.setId(9L);
        q.setStatus("REJECTED");
        when(poolMapper.selectById(9L)).thenReturn(q);

        assertThatThrownBy(() -> service.approve(9L, 100L))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("已审核过");
    }

    @Test
    void rejectMarksRowWithoutTouchingKb() throws Exception {
        LowConfidenceQuestion q = new LowConfidenceQuestion();
        q.setId(11L);
        q.setStatus("PENDING");
        when(poolMapper.selectById(11L)).thenReturn(q);

        LowConfidenceQuestionResponse out = service.reject(11L, 100L);

        assertThat(out.getStatus()).isEqualTo("REJECTED");
        verify(kbService, times(0)).uploadText(anyString(), anyString(), any(), anyString());
    }

    @Test
    void buildSnapshotKeepsAtMostThreeTitles() {
        assertThat(LowConfidencePoolService.buildSnapshot(null)).isNull();
        assertThat(LowConfidencePoolService.buildSnapshot(List.of()))
                .isNull();
        String s = LowConfidencePoolService.buildSnapshot(List.of("A", "B", "C", "D"));
        assertThat(s).contains("1. A").contains("3. C").doesNotContain("D");
    }
}

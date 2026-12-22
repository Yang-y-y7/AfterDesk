package com.afterdesk.modules.knowledge.application;

import com.afterdesk.platform.exception.BizException;
import com.afterdesk.modules.knowledge.adapter.mapper.LowConfidenceQuestionMapper;
import com.afterdesk.modules.knowledge.adapter.persistence.LowConfidenceQuestion;
import com.afterdesk.modules.knowledge.api.KbUploadResponse;
import com.afterdesk.modules.knowledge.api.LowConfidenceQuestionResponse;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 低置信问题池闭环（ticket #14 / PRD T9）：
 * 落池（弱证据去重计数）→ 人工审核 → 通过后生成知识文档走既有摄取管道回写 → 拒答场景逐月收敛。
 * 对外（api 层）统一返回 {@link LowConfidenceQuestionResponse}，持久化实体不出 application（R2）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LowConfidencePoolService {

    /** 审核通过后的知识文档分类，管理页按它筛「补录的答案」 */
    public static final String REVIEW_CATEGORY = "审核补充";
    private static final int SNAPSHOT_MAX = 3;

    private final LowConfidenceQuestionMapper poolMapper;
    private final KbService kbService;

    /**
     * 落池（ticket #14）：同一问题在池里还是 PENDING 时只累加计数与最近出现时间，
     * 不重复建行——审核人看到的是「这个问题被问过 N 次」，优先级天然清晰。
     */
    @Transactional
    public void record(Long userId, Long sessionId, String source, String question,
                       double topScore, String signal, String debug, String snapshot) {
        LowConfidenceQuestion existing = poolMapper.selectOne(Wrappers.<LowConfidenceQuestion>lambdaQuery()
                .eq(LowConfidenceQuestion::getQuestion, question)
                .eq(LowConfidenceQuestion::getStatus, "PENDING")
                .last("limit 1"));
        if (existing != null) {
            LowConfidenceQuestion patch = new LowConfidenceQuestion();
            patch.setId(existing.getId());
            patch.setSeenCount(existing.getSeenCount() == null ? 2 : existing.getSeenCount() + 1);
            patch.setLastSeenAt(LocalDateTime.now());
            poolMapper.updateById(patch);
            return;
        }

        LowConfidenceQuestion q = new LowConfidenceQuestion();
        q.setQuestion(truncate(question, 500));
        q.setUserId(userId);
        q.setSessionId(sessionId);
        q.setSource(source);
        q.setTopScore(topScore);
        q.setSignalKind(signal);
        q.setDebug(truncate(debug, 500));
        q.setSnapshot(truncate(snapshot, 2000));
        q.setStatus("PENDING");
        q.setSeenCount(1);
        q.setLastSeenAt(LocalDateTime.now());
        poolMapper.insert(q);
        log.info("low-confidence question recorded id={} signal={} topScore={}", q.getId(), signal, topScore);
    }

    /** 审核分页，status 为空表示全部；默认按出现次数优先展示 */
    public IPage<LowConfidenceQuestionResponse> page(String status, Integer page, Integer size) {
        return poolMapper.selectPage(com.afterdesk.platform.api.Pages.of(page, size),
                        Wrappers.<LowConfidenceQuestion>lambdaQuery()
                                .eq(status != null && !status.isBlank(), LowConfidenceQuestion::getStatus, status)
                                .orderByDesc(LowConfidenceQuestion::getSeenCount)
                                .orderByDesc(LowConfidenceQuestion::getId))
                .convert(KnowledgeAssembler::lowConfidenceQuestion);
    }

    /**
     * 审核通过：生成 Markdown 知识文档走既有摄取管道（KbService.uploadText），
     * 文档 id 回写池行——审核人后续在知识库面板能看到这份「补录的答案」。
     *
     * @return 审核后的视图对象（status=APPROVED，含回写的 docId）
     */
    @Transactional
    public LowConfidenceQuestionResponse approve(Long id, Long reviewerId) {
        LowConfidenceQuestion q = require(id);
        if (!"PENDING".equals(q.getStatus())) throw BizException.conflict("该问题已审核过");
        try {
            String title = "[低置信补充] " + truncate(q.getQuestion(), 60);
            KbUploadResponse up = kbService.uploadText(title, REVIEW_CATEGORY, reviewerId, buildDoc(q));
            q.setDocId(up.id());
            log.info("low-confidence approved id={} docId={}", id, up.id());
        } catch (Exception e) {
            log.error("low-confidence approve failed id={}", id, e);
            throw BizException.conflict("知识文档生成失败：" + e.getMessage());
        }
        q.setStatus("APPROVED");
        q.setReviewedBy(reviewerId);
        q.setReviewedAt(LocalDateTime.now());
        poolMapper.updateById(q);
        return KnowledgeAssembler.lowConfidenceQuestion(q);
    }

    /**
     * 审核拒绝：不生成文档，只标记。
     *
     * @return 审核后的响应对象（status=REJECTED）
     */
    @Transactional
    public LowConfidenceQuestionResponse reject(Long id, Long reviewerId) {
        LowConfidenceQuestion q = require(id);
        if (!"PENDING".equals(q.getStatus())) throw BizException.conflict("该问题已审核过");
        q.setStatus("REJECTED");
        q.setReviewedBy(reviewerId);
        q.setReviewedAt(LocalDateTime.now());
        poolMapper.updateById(q);
        return KnowledgeAssembler.lowConfidenceQuestion(q);
    }

    /** 审核人视角的文档正文：问题、信号、检索快照、建议的补录框架 */
    private String buildDoc(LowConfidenceQuestion q) {
        StringBuilder sb = new StringBuilder();
        sb.append("# 低置信问题补充：").append(q.getQuestion()).append("\n\n");
        sb.append("> 来源：低置信池审核补充（").append(q.getSource()).append("）；\n")
                .append("> 原始信号：").append(q.getSignalKind())
                .append("，最高分 ").append(q.getTopScore() == null ? "-" : String.format("%.3f", q.getTopScore()))
                .append("，出现 ").append(q.getSeenCount() == null ? 1 : q.getSeenCount()).append(" 次；\n")
                .append("> 请核对下方框架后由知识库管理员补充准确条款。\n\n");
        sb.append("## 用户问题\n\n").append(q.getQuestion()).append("\n\n");
        if (q.getSnapshot() != null && !q.getSnapshot().isBlank()) {
            sb.append("## 检索命中的近似片段\n\n").append(q.getSnapshot()).append("\n\n");
        }
        sb.append("## 待补充的标准答案\n\n（请在此补充准确条款后保存）\n");
        return sb.toString();
    }

    private LowConfidenceQuestion require(Long id) {
        LowConfidenceQuestion q = poolMapper.selectById(id);
        if (q == null) throw BizException.notFound("低置信问题不存在");
        return q;
    }

    private static String truncate(String text, int max) {
        if (text == null) return null;
        return text.length() <= max ? text : text.substring(0, max);
    }

    /** 快照拼装：前 N 条命中的标题与摘要（落池点共用，控制长度防列溢出） */
    public static String buildSnapshot(List<String> titles) {
        if (titles == null || titles.isEmpty()) return null;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(SNAPSHOT_MAX, titles.size()); i++) {
            sb.append(i + 1).append(". ").append(titles.get(i)).append("\n");
        }
        return sb.toString().trim();
    }
}

package com.afterdesk.modules.knowledge.application;

import com.afterdesk.modules.knowledge.adapter.persistence.KbDocument;
import com.afterdesk.modules.knowledge.adapter.mapper.KbChunkMapper;
import com.afterdesk.modules.knowledge.adapter.mapper.KbDocumentMapper;
import com.afterdesk.modules.knowledge.adapter.mapper.KbIngestFailureMapper;
import com.afterdesk.modules.knowledge.domain.port.DocumentIndex;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;

/**
 * 文档删除编排（PRD T6.1 v1.3 / R5 / ticket #11a）：三存储跨事务双写窗口无法靠
 * 统一顺序消除（原 KbService.delete 在 @Transactional 内直调 Milvus/ES，回滚不对称），
 * 改为可补偿三步——
 * <ol>
 *   <li>事务内「标记不参与检索」：删 MySQL chunk 行（检索召回后按 chunk 存在性过滤，
 *       已删文档立即从结果中消失）+ 逻辑删文档行；</li>
 *   <li>事务提交后异步清外部索引（ES/Milvus，幂等）；成功置 {@code chunk_count=0}
 *       作为「已清干净」标记（复用既有列，不新增表列）；</li>
 *   <li>外部清理失败只记日志不回滚——{@code chunk_count} 仍 &gt;0，孤儿清扫
 *       {@link #sweepOrphans(int)} 下轮重放补齐。</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentRemoval {

    private final KbDocumentMapper documentMapper;
    private final KbChunkMapper chunkMapper;
    /** 失败补偿表为可选接线（无 MQ 环境可为 null，与 KbService 既有判空口径一致） */
    private final KbIngestFailureMapper failureMapper;
    private final DocumentIndex documentIndex;

    /** 删除一篇文档：事务内标记 + 提交后清外部索引；外部失败留孤儿由清扫重放 */
    @Transactional
    public void remove(Long id) {
        KbDocument doc = documentMapper.selectById(id);
        if (doc == null) throw com.afterdesk.platform.exception.BizException.notFound("文档不存在");

        // 第一步（R5 可补偿语义）：标记不参与检索——chunk 行先消失，检索召回的孤儿 chunkId
        // 在 RetrievalService 补元数据时按存在性过滤，窗口期内不会把已删内容返回给用户
        chunkMapper.hardDeleteByDocument(id);
        documentMapper.update(null, Wrappers.<KbDocument>lambdaUpdate()
                .set(KbDocument::getFileHash, null)
                .eq(KbDocument::getId, id));
        documentMapper.deleteById(id);
        // 文档删了，它的失败补偿记录也要收尾，否则后台一直提示「解析失败 N」
        if (failureMapper != null) {
            failureMapper.update(null, Wrappers.<com.afterdesk.modules.knowledge.adapter.persistence.KbIngestFailure>lambdaUpdate()
                    .set(com.afterdesk.modules.knowledge.adapter.persistence.KbIngestFailure::getResolved, 1)
                    .set(com.afterdesk.modules.knowledge.adapter.persistence.KbIngestFailure::getUpdatedAt, java.time.LocalDateTime.now())
                    .eq(com.afterdesk.modules.knowledge.adapter.persistence.KbIngestFailure::getDocumentId, id));
        }
        log.info("kb document removed: {} ({})", id, doc.getTitle());

        runExternalPurgeAfterCommit(id);
    }

    /** 孤儿重放（KbIngestSweepJob 定时调）：已删但外部索引未清干净的文档重删，幂等 */
    public int sweepOrphans(int limit) {
        List<Long> ids = documentMapper.selectDeletedWithIndex(limit);
        for (Long id : ids) {
            purgeExternal(id);
        }
        return ids.size();
    }

    /** 事务提交后清外部；无事务上下文（测试 / sweep 重放路径）直接执行 */
    private void runExternalPurgeAfterCommit(Long id) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    purgeExternal(id);
                }
            });
        } else {
            purgeExternal(id);
        }
    }

    /**
     * 清外部索引（走 DocumentIndex.delete，三存储幂等——MySQL chunk 已在事务内删掉，
     * 重删是 no-op）；成功置 {@code chunk_count=0} 表示「已清干净」，
     * 失败只留日志——孤儿由 sweep 按标记重放。
     */
    void purgeExternal(Long id) {
        try {
            documentIndex.delete(id);
            documentMapper.update(null, Wrappers.<KbDocument>lambdaUpdate()
                    .set(KbDocument::getChunkCount, 0)
                    .eq(KbDocument::getId, id));
            log.info("external index purged for removed document {}", id);
        } catch (Exception e) {
            // 不回滚删除事务：chunk_count 仍 >0 就是孤儿标记，清扫任务会重放补齐
            log.error("orphan cleanup left for removed document {}: {}", id, e.getMessage());
        }
    }
}

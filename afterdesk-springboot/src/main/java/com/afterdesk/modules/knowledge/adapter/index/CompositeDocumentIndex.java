package com.afterdesk.modules.knowledge.adapter.index;

import com.afterdesk.modules.knowledge.adapter.persistence.KbChunk;
import com.afterdesk.modules.knowledge.adapter.index.ElasticKeywordIndex;
import com.afterdesk.modules.knowledge.adapter.mapper.KbChunkMapper;
import com.afterdesk.modules.knowledge.adapter.vector.MilvusVectorStore;
import com.afterdesk.modules.knowledge.domain.port.DocumentIndex;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * DocumentIndex 的三存储组合实现（PRD T6.1 / ticket #11a）：
 * MySQL chunk 行 + ES 关键词索引 + Milvus 向量，一处代码覆盖全部写删路径。
 *
 * <p>各外部存储的删除均为幂等操作（Milvus 按 document_id 过滤删、ES 按 doc_id 删、
 * MySQL 按文档硬删），因此 replace 先整批清旧再写入、delete 重复调用都是安全的。
 * Milvus/ES 不可用时它们内部静默降级（跳过写入/删除），MySQL 是事实源——
 * 外部存储的欠账由删除编排的孤儿清扫重放补齐（ticket #11a 一致性语义）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CompositeDocumentIndex implements DocumentIndex {

    /** 与既有摄取流水线一致的嵌入模型标识（写进 chunk 行便于模型切换时排查） */
    private static final String EMBEDDING_MODEL = "qwen3.7-text-embedding-flash";

    private final KbChunkMapper chunkMapper;
    private final MilvusVectorStore vectorStore;
    private final ElasticKeywordIndex keywordIndex;

    @Override
    public void replace(Long documentId, String title, String category, List<IndexedChunk> chunks) {
        // 幂等第一步：三存储旧数据整批清掉，任何一步失败都不会留下新旧混合的索引
        purge(documentId);

        List<Long> ids = new ArrayList<>(chunks.size());
        List<Long> docIds = new ArrayList<>(chunks.size());
        List<Integer> nos = new ArrayList<>(chunks.size());
        List<String> cats = new ArrayList<>(chunks.size());
        List<float[]> vectors = new ArrayList<>(chunks.size());
        List<KbChunk> rows = new ArrayList<>(chunks.size());

        for (IndexedChunk c : chunks) {
            KbChunk row = new KbChunk();
            row.setDocumentId(documentId);
            row.setChunkNo(c.chunkNo());
            row.setParentNo(c.parentNo());
            row.setTitlePath(c.titlePath());
            row.setContent(c.content());
            row.setParentContent(c.parentContent());
            row.setTokenCount(c.content() == null ? 0 : c.content().length());
            row.setEmbeddingModel(EMBEDDING_MODEL);
            chunkMapper.insert(row);
            rows.add(row);

            ids.add(row.getId());
            docIds.add(documentId);
            nos.add(c.chunkNo());
            cats.add(category);
            vectors.add(c.vector());
        }

        vectorStore.insert(ids, docIds, nos, cats, vectors);
        keywordIndex.indexChunks(rows, title, category);
        log.info("document index replaced: doc={} chunks={}", documentId, chunks.size());
    }

    @Override
    public void delete(Long documentId) {
        purge(documentId);
        log.info("document index deleted: doc={}", documentId);
    }

    /** 三存储清理的唯一入口：MySQL chunk 行 + ES 关键词 + Milvus 向量（全部幂等） */
    private void purge(Long documentId) {
        chunkMapper.hardDeleteByDocument(documentId);
        keywordIndex.deleteByDoc(documentId);
        vectorStore.deleteByDocument(documentId);
    }
}

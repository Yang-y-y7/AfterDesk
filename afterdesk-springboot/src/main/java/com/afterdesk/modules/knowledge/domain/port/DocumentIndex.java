package com.afterdesk.modules.knowledge.domain.port;

import java.util.List;

/**
 * 知识文档索引 seam（PRD T6.1 / ticket #11a）：MySQL chunk 行 / ES 关键词 / Milvus 向量
 * 三存储的幂等写删单点。三处分散的清理代码（KbIngestService 两处 + KbService.delete 一处）
 * 收口为本接口；一致性不追求跨存储事务，靠「可补偿」——删除路径见
 * {@code DocumentRemoval}（先标记不参与检索 → 提交后清外部 → 失败留孤儿清扫重放）。
 *
 * <p>domain/port 零框架依赖：实现（adapter）组合三存储组件，消费方（ingest / removal）
 * 只依赖本接口，重入测试用内存 adapter 替换。
 */
public interface DocumentIndex {

    /**
     * 一条待索引的子块（向量已由调用方算好；chunkId 由 MySQL 自增产生，不在此携带）。
     *
     * @param chunkNo       子块序号
     * @param parentNo      父块序号（可空）
     * @param titlePath     标题路径（父子块层级）
     * @param content       子块正文（向量化与 ES 分词的内容）
     * @param parentContent 父块正文（检索命中子块时拼上下文用）
     * @param vector        嵌入向量
     */
    record IndexedChunk(int chunkNo, Integer parentNo, String titlePath,
                        String content, String parentContent, float[] vector) {}

    /**
     * 幂等替换：先清三存储该文档全部旧块，再写入新块。
     * 重新解析可重复调用，以最后一次写入为准，不残留旧数据。
     *
     * @param documentId 文档 id
     * @param title      文档标题（ES 索引字段）
     * @param category   分类（ES 索引与 Milvus 过滤字段）
     * @param chunks     待索引块（含向量）
     */
    void replace(Long documentId, String title, String category, List<IndexedChunk> chunks);

    /**
     * 幂等删除：三存储该文档全部索引数据清干净。
     * 重复调用无副作用（存储已空时为 no-op），供删除编排与孤儿清扫重放共用。
     */
    void delete(Long documentId);
}

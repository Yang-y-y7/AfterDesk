package com.afterdesk.modules.knowledge.support;

import com.afterdesk.modules.knowledge.domain.port.DocumentIndex;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 测试用内存 DocumentIndex（ticket #11a 重入测试的事实源）：
 * 记录 replace/delete 调用次数与当前索引内容，可注入 delete 故障模拟「外部清理中断」。
 */
public class InMemoryDocumentIndex implements DocumentIndex {

    /** 当前索引内容（docId → 块列表），替代三存储的聚合视图 */
    public final Map<Long, List<IndexedChunk>> store = new HashMap<>();

    public final AtomicInteger replaceCalls = new AtomicInteger();
    public final AtomicInteger deleteCalls = new AtomicInteger();

    /** >0 时接下来的 delete 调用抛异常并消耗次数（模拟 ES/Milvus 中断），清空动作不执行 */
    public int failDeleteTimes = 0;

    @Override
    public void replace(Long documentId, String title, String category, List<IndexedChunk> chunks) {
        replaceCalls.incrementAndGet();
        store.put(documentId, new ArrayList<>(chunks));
    }

    @Override
    public void delete(Long documentId) {
        deleteCalls.incrementAndGet();
        if (failDeleteTimes > 0) {
            failDeleteTimes--;
            throw new IllegalStateException("external index down");
        }
        store.remove(documentId);
    }

    /** 该文档是否仍有索引数据（true = 孤儿未清） */
    public boolean hasIndex(Long documentId) {
        return store.containsKey(documentId);
    }
}

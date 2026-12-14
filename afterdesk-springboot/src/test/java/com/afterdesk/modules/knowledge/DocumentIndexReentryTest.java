package com.afterdesk.modules.knowledge;

import com.afterdesk.modules.knowledge.domain.port.DocumentIndex;
import com.afterdesk.modules.knowledge.support.InMemoryDocumentIndex;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * DocumentIndex 重入语义（ticket #11a / T6.1 验收）：
 * replace 幂等重入只留最后一批；delete 重复调用无副作用；中断重放后无孤儿残留。
 */
class DocumentIndexReentryTest {

    private static DocumentIndex.IndexedChunk chunk(int no, String text) {
        return new DocumentIndex.IndexedChunk(no, null, "T", text, null, new float[4]);
    }

    @Test
    void replaceReentryKeepsOnlyLatestBatch() {
        InMemoryDocumentIndex index = new InMemoryDocumentIndex();

        index.replace(1L, "标题", "policy", List.of(chunk(1, "旧版本一"), chunk(2, "旧版本二")));
        assertEquals(2, index.store.get(1L).size(), "首批写入生效");

        index.replace(1L, "标题", "policy", List.of(chunk(1, "新版本")));
        assertEquals(1, index.store.get(1L).size(), "重入后只留最后一批");
        assertEquals("新版本", index.store.get(1L).get(0).content(), "内容为最新批次");
        assertEquals(2, index.replaceCalls.get());
    }

    @Test
    void deleteIsIdempotentAndRepeatable() {
        InMemoryDocumentIndex index = new InMemoryDocumentIndex();
        index.replace(1L, "标题", "policy", List.of(chunk(1, "内容")));

        index.delete(1L);
        index.delete(1L); // 已空的存储再删是 no-op，不抛异常
        assertFalse(index.hasIndex(1L));
        assertEquals(2, index.deleteCalls.get());
    }

    @Test
    void interruptedDeleteReplayLeavesNoOrphan() {
        InMemoryDocumentIndex index = new InMemoryDocumentIndex();
        index.replace(1L, "标题", "policy", List.of(chunk(1, "内容")));
        index.failDeleteTimes = 1;

        assertThrows(IllegalStateException.class, () -> index.delete(1L), "外部清理中断要抛给编排层");
        assertTrue(index.hasIndex(1L), "中断后索引仍在——编排层靠标记重放");

        // 重放：外部恢复后重复删除（幂等），孤儿清干净
        index.delete(1L);
        assertFalse(index.hasIndex(1L), "重放后不残留孤儿");
    }

    @Test
    void multiDocumentIsolation() {
        InMemoryDocumentIndex index = new InMemoryDocumentIndex();
        index.replace(1L, "A", "policy", List.of(chunk(1, "甲")));
        index.replace(2L, "B", "general", List.of(chunk(1, "乙")));

        index.delete(1L);
        assertFalse(index.hasIndex(1L));
        assertTrue(index.hasIndex(2L), "删除只影响本文档");
    }
}

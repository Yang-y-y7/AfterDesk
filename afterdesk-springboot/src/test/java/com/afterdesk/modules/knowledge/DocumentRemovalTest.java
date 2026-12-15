package com.afterdesk.modules.knowledge;

import com.afterdesk.modules.knowledge.adapter.persistence.KbDocument;
import com.afterdesk.modules.knowledge.adapter.mapper.KbChunkMapper;
import com.afterdesk.modules.knowledge.adapter.mapper.KbDocumentMapper;
import com.afterdesk.modules.knowledge.application.DocumentRemoval;
import com.afterdesk.modules.knowledge.domain.port.DocumentIndex;
import com.afterdesk.modules.knowledge.support.InMemoryDocumentIndex;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 删除编排语义（ticket #11a / T6.1 v1.3 / R5）：
 * 事务内只做「标记不参与检索 + 删元数据」，外部索引在事务提交后清（可补偿）；
 * 外部清理失败不回滚删除，留孤儿标记（chunk_count 仍 >0）由 sweep 重放补齐。
 * Mockito 对 documentMapper.update 的调用计数：事务内 1 次（fileHash 置空），
 * 外部清理成功再加 1 次（chunk_count=0「已清干净」标记）。
 */
class DocumentRemovalTest {

    KbDocumentMapper documentMapper = Mockito.mock(KbDocumentMapper.class);
    KbChunkMapper chunkMapper = Mockito.mock(KbChunkMapper.class);
    InMemoryDocumentIndex index = new InMemoryDocumentIndex();
    DocumentRemoval removal;

    @org.junit.jupiter.api.BeforeAll
    static void initMybatisPlusMetadata() {
        // LambdaUpdateWrapper 需要 TableInfo 缓存；单测无 MyBatis 容器，手动初始化一次
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(
                new org.apache.ibatis.builder.MapperBuilderAssistant(
                        new com.baomidou.mybatisplus.core.MybatisConfiguration(), ""),
                KbDocument.class);
    }

    @BeforeEach
    void setUp() {
        removal = new DocumentRemoval(documentMapper, chunkMapper, null, index);
        when(documentMapper.update(any(), any())).thenReturn(1);
        when(documentMapper.deleteById(Mockito.any(Long.class))).thenReturn(1);
        when(chunkMapper.hardDeleteByDocument(any())).thenReturn(3);

        KbDocument doc = new KbDocument();
        doc.setId(1L);
        doc.setTitle("退货政策");
        doc.setChunkCount(3);
        when(documentMapper.selectById(1L)).thenReturn(doc);
        when(documentMapper.selectById(404L)).thenReturn(null);

        KbDocument doc2 = new KbDocument();
        doc2.setId(2L);
        doc2.setTitle("运费说明");
        doc2.setChunkCount(1);
        when(documentMapper.selectById(2L)).thenReturn(doc2);
    }

    private void seedIndex() {
        index.replace(1L, "退货政策", "policy", List.of(
                new DocumentIndex.IndexedChunk(1, null, "T", "内容", null, new float[4])));
    }

    @Test
    void removeMarksMetadataAndPurgesExternal() {
        seedIndex();

        removal.remove(1L);

        verify(chunkMapper).hardDeleteByDocument(1L);
        verify(documentMapper).deleteById(1L);
        // 无事务同步（单测直调）→ 提交路径直接执行外部清理：事务内 1 次 + 清干净标记 1 次
        verify(documentMapper, times(2)).update(any(), any());
        assertFalse(index.hasIndex(1L), "外部索引清干净");
    }

    @Test
    void removeNotFoundThrows() {
        assertThrows(com.afterdesk.platform.exception.BizException.class, () -> removal.remove(404L));
    }

    @Test
    void externalFailureLeavesOrphanMarkThenSweepReplays() {
        seedIndex();
        index.failDeleteTimes = 1; // 模拟提交后外部清理中断（只失败一次，sweep 重放时外部已恢复）

        removal.remove(1L);

        assertTrue(index.hasIndex(1L), "外部失败 → 索引仍在（孤儿）");
        // 只发生事务内 1 次 update：清干净标记（chunk_count=0）未写 → 孤儿标记保留
        verify(documentMapper, times(1)).update(any(), any());

        // sweep 重放：查到孤儿（deleted=1 且 chunk_count>0）→ 重删成功 → 清干净
        when(documentMapper.selectDeletedWithIndex(50)).thenReturn(List.of(1L));
        int n = removal.sweepOrphans(50);

        assertEquals(1, n);
        assertFalse(index.hasIndex(1L), "重放后不残留孤儿");
        verify(documentMapper, times(2)).update(any(), any());
    }

    @Test
    void multiDocumentIsolationDuringSweep() {
        seedIndex();
        index.replace(2L, "运费说明", "general", List.of(
                new DocumentIndex.IndexedChunk(1, null, "T", "乙", null, new float[4])));
        index.failDeleteTimes = 1;
        removal.remove(2L); // doc2 外部清理失败（doc2 selectById 需存在）

        // doc1 正常删除不受影响
        removal.remove(1L);
        assertFalse(index.hasIndex(1L), "doc1 正常清干净");
        assertTrue(index.hasIndex(2L), "doc2 孤儿保留待重放");

        when(documentMapper.selectDeletedWithIndex(50)).thenReturn(List.of(2L));
        removal.sweepOrphans(50);
        assertFalse(index.hasIndex(2L), "doc2 重放后清干净");
    }
}

package com.afterdesk.modules.knowledge;

import com.afterdesk.modules.agent.application.ToolRuntime;
import com.afterdesk.modules.agent.application.tools.PolicyTools;
import com.afterdesk.modules.knowledge.adapter.config.RagProperties;
import com.afterdesk.modules.knowledge.adapter.embedding.EmbeddingService;
import com.afterdesk.modules.knowledge.adapter.index.ElasticKeywordIndex;
import com.afterdesk.modules.knowledge.adapter.mapper.KbChunkMapper;
import com.afterdesk.modules.knowledge.adapter.mapper.KbDocumentMapper;
import com.afterdesk.modules.knowledge.adapter.mapper.LowConfidenceQuestionMapper;
import com.afterdesk.modules.knowledge.adapter.persistence.KbChunk;
import com.afterdesk.modules.knowledge.adapter.persistence.LowConfidenceQuestion;
import com.afterdesk.modules.knowledge.adapter.rerank.RerankService;
import com.afterdesk.modules.knowledge.adapter.rewrite.QueryRewriter;
import com.afterdesk.modules.knowledge.adapter.vector.MilvusVectorStore;
import com.afterdesk.modules.knowledge.application.KbService;
import com.afterdesk.modules.knowledge.application.LowConfidencePoolService;
import com.afterdesk.modules.knowledge.application.RetrievalService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.ai.chat.model.ToolContext;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 弱证据信号的端到端回归网：PolicyTools → 真实 RetrievalService → 真实 LowConfidencePoolService → 落库。
 *
 * <p>锁定的缺陷（ticket #14 后续）：RetrievalService 在「精排分数低于阈值」时返回的 Result 主动清空
 * citations，PolicyTools 曾用 {@code citations.isEmpty() ? NO_HIT : WEAK_EVIDENCE} 反推信号，
 * 导致 WEAK_EVIDENCE 分支永远不可达——所有拒答都被记成 NO_HIT。方案 A 把信号判定上移到检索层
 * （Result.signalKind），PolicyTools 直接透传。本测试用真实的检索编排与落池编排，只桩掉外部存储
 * 与模型，确保低分路径确实把 WEAK_EVIDENCE 写进 low_confidence_question。
 *
 * <p>mock 边界：EmbeddingService / Milvus / ES / Rerank / QueryRewriter / 各 Mapper 全部桩化，
 * 不起 Spring 上下文、不连任何中间件——但 Result 构造、信号透传、去重落池都是真实代码。
 */
class PolicyToolsLowConfidenceSignalTest {

    private static final double THRESHOLD = 0.75;

    private final EmbeddingService embeddingService = Mockito.mock(EmbeddingService.class);
    private final MilvusVectorStore vectorStore = Mockito.mock(MilvusVectorStore.class);
    private final ElasticKeywordIndex keywordIndex = Mockito.mock(ElasticKeywordIndex.class);
    private final KbChunkMapper chunkMapper = Mockito.mock(KbChunkMapper.class);
    private final KbDocumentMapper documentMapper = Mockito.mock(KbDocumentMapper.class);
    private final RerankService rerankService = Mockito.mock(RerankService.class);
    private final QueryRewriter queryRewriter = Mockito.mock(QueryRewriter.class);
    private final LowConfidenceQuestionMapper poolMapper = Mockito.mock(LowConfidenceQuestionMapper.class);
    private final KbService kbService = Mockito.mock(KbService.class);

    private RagProperties props;
    private RetrievalService retrievalService;
    private LowConfidencePoolService poolService;
    private PolicyTools policyTools;

    @BeforeEach
    void setUp() {
        props = new RagProperties();
        props.setRecallTopK(12);
        props.setFinalTopK(8);
        props.setRrfK(60);
        props.setScoreThreshold(THRESHOLD);
        props.setQueryRewrite(false);
        props.getRerank().setTopN(8);

        retrievalService = new RetrievalService(embeddingService, vectorStore, keywordIndex,
                chunkMapper, documentMapper, rerankService, queryRewriter, props, new SimpleMeterRegistry());
        poolService = new LowConfidencePoolService(poolMapper, kbService);
        policyTools = new PolicyTools(retrievalService, poolService);

        // 落池去重查询默认返回 null（池里没有同问题），让 record 走 insert 分支
        when(poolMapper.selectOne(any())).thenReturn(null);
    }

    /** 构造一个带真实 ToolRuntime 的 ToolContext（getMetadataOrDefault 从 context.get("runtime") 取值） */
    private ToolContext context() {
        return new ToolContext(Map.of("runtime", ToolRuntime.of(1L, 2L, null)));
    }

    /** 让两路都召回到 chunk，精排打出 score 分；返回该 chunk */
    private KbChunk stubRecallWithRerankScore(double score) {
        when(embeddingService.embed(anyList())).thenReturn(List.of(new float[1024]));
        when(vectorStore.search(any(float[].class), anyInt(), any()))
                .thenReturn(List.of(new MilvusVectorStore.Hit(100L, 0.9)));
        when(keywordIndex.search(anyString(), anyInt(), any()))
                .thenReturn(List.of(new ElasticKeywordIndex.Hit(100L, 0.8)));

        KbChunk chunk = new KbChunk();
        chunk.setId(100L);
        chunk.setDocumentId(10L);
        chunk.setContent("七天无理由退货条款内容");
        when(chunkMapper.selectBatchIds(any())).thenReturn(List.of(chunk));
        when(rerankService.rerank(anyString(), anyList()))
                .thenReturn(List.of(new RerankService.Scored(0, score)));
        return chunk;
    }

    /**
     * 核心回归：精排分数低于阈值 → 拒答 → 落池信号必须是 WEAK_EVIDENCE，且保留真实 topScore。
     * 旧实现（citations.isEmpty() 反推）在这里会写成 NO_HIT，本用例即为此而设。
     */
    @Test
    void belowThresholdIsRecordedAsWeakEvidence() {
        stubRecallWithRerankScore(0.42);

        String answer = policyTools.queryAfterSalePolicy("七天无理由退货吗", context());

        assertThat(answer).contains("没有检索到可靠的政策条款");
        ArgumentCaptor<LowConfidenceQuestion> captor = ArgumentCaptor.forClass(LowConfidenceQuestion.class);
        verify(poolMapper).insert(captor.capture());
        LowConfidenceQuestion saved = captor.getValue();
        assertThat(saved.getSignalKind()).isEqualTo(RetrievalService.SIGNAL_WEAK_EVIDENCE);
        assertThat(saved.getTopScore()).isEqualTo(0.42);
        assertThat(saved.getStatus()).isEqualTo("PENDING");
        assertThat(saved.getSource()).isEqualTo("KNOWLEDGE_TOOL");
    }

    /** 对照：两路都无召回 → NO_HIT，确保方案 A 没有把无召回场景误改成 WEAK_EVIDENCE */
    @Test
    void noRecallIsRecordedAsNoHit() {
        when(embeddingService.embed(anyList())).thenReturn(List.of(new float[1024]));
        when(vectorStore.search(any(float[].class), anyInt(), any())).thenReturn(List.of());
        when(keywordIndex.search(anyString(), anyInt(), any())).thenReturn(List.of());

        policyTools.queryAfterSalePolicy(" completely-unrelated ", context());

        ArgumentCaptor<LowConfidenceQuestion> captor = ArgumentCaptor.forClass(LowConfidenceQuestion.class);
        verify(poolMapper).insert(captor.capture());
        assertThat(captor.getValue().getSignalKind()).isEqualTo(RetrievalService.SIGNAL_NO_HIT);
    }

    /** 对照：精排分数过阈值 → 正常命中，不落池 */
    @Test
    void aboveThresholdDoesNotRecord() {
        stubRecallWithRerankScore(0.91);

        String answer = policyTools.queryAfterSalePolicy("七天无理由退货吗", context());

        assertThat(answer).doesNotContain("没有检索到可靠的政策条款");
        verify(poolMapper, never()).insert(Mockito.<LowConfidenceQuestion>any());
    }
}

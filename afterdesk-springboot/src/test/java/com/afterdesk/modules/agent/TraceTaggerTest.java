package com.afterdesk.modules.agent;

import com.afterdesk.modules.agent.application.IntentDecision;
import com.afterdesk.modules.agent.application.IntentLabel;
import com.afterdesk.modules.agent.application.TraceTagger;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * TraceTagger 单测（ticket #15）：观测层「永不阻断业务」的契约——
 * 无 span 上下文（NoopSpan）、null 决策、null 字段都必须静默安全。
 * Langfuse 端可见性属真环境手测（PRD T10 验收挂起项）。
 */
class TraceTaggerTest {

    @Test
    void taggingWithoutSpanContextIsSilentlySafe() {
        // Span.current() 无上下文时返回 NoopSpan：setAttribute 静默无效，不抛异常
        assertThatCode(() -> TraceTagger.tagIntent(1L,
                new IntentDecision(IntentLabel.REFUND_RETURN, 0.9), 120L))
                .doesNotThrowAnyException();
    }

    @Test
    void nullDecisionAndNullFieldsAreSafe() {
        assertThatCode(() -> TraceTagger.tagIntent(null, null, 0L)).doesNotThrowAnyException();
        assertThatCode(() -> TraceTagger.tagIntent(null,
                new IntentDecision(null, null), 0L)).doesNotThrowAnyException();
    }

    @Test
    void fallbackDecisionTagsWithoutThrowing() {
        // 分类兜底路径（OTHER, 0.0）也要能打标——观测不能在降级时缺席
        assertThatCode(() -> TraceTagger.tagIntent(2L, IntentDecision.fallback(), 5L))
                .doesNotThrowAnyException();
    }
}

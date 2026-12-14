package com.afterdesk.modules.agent.application;

import io.opentelemetry.api.trace.Span;

/**
 * TraceTagger（ticket #15 / PRD T10）：把意图与置信度写入当前 span attributes，
 * Langfuse（经 OTLP）里每轮对话可见「分类成什么、多确信、走了哪档路由」。
 *
 * 无 span 上下文（未启用 tracing / 单元测试）时 Span.current() 是 NoopSpan，
 * setAttribute 静默无效——观测层永远不阻断业务。
 */
public final class TraceTagger {

    private TraceTagger() {
    }

    /** 意图分类结果打标（分类节点调用）：意图、置信度、路由档位与优先级 */
    public static void tagIntent(Long sessionId, IntentDecision decision, long costMs) {
        if (decision == null) return;
        Span span = Span.current();
        if (sessionId != null) span.setAttribute("afterdesk.session_id", sessionId);
        if (decision.intent() != null) {
            span.setAttribute("afterdesk.intent", decision.intent().name());
            span.setAttribute("afterdesk.intent_tier", decision.intent().tier().name());
            span.setAttribute("afterdesk.intent_priority", decision.intent().priority());
        }
        if (decision.confidence() != null) {
            span.setAttribute("afterdesk.intent_confidence", decision.confidence());
        }
        span.setAttribute("afterdesk.classify_cost_ms", costMs);
    }
}

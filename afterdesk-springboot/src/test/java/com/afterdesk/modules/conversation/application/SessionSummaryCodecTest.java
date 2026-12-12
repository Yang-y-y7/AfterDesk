package com.afterdesk.modules.conversation.application;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * ai_summary 双 key JSON 语义回归网（ticket #12 / T7.1，D19）。
 *
 * 期望侧为独立事实源：canonical 结构 {handoff:{summary,at}, rolling:{summary,at}}；
 * 兼容 legacy 交接摘要 {summary, at}（存量环境已写入的数据）。写入规则：
 * withRolling 保留既有 handoff（与 legacy summary），withHandoff 归一格式并保留 rolling；
 * 脏 JSON 一律视为空、不抛异常（摘要是可选增强，绝不能让对话主流程挂掉）。
 */
class SessionSummaryCodecTest {

    private static final ObjectMapper M = new ObjectMapper();

    private static JsonNode parse(String json) throws Exception {
        return M.readTree(json);
    }

    // ---------- readRolling ----------

    @Test
    void readRolling_fromCanonical() throws Exception {
        String json = "{\"handoff\":{\"summary\":\"交接\",\"at\":\"t1\"},"
                + "\"rolling\":{\"summary\":\"进展\",\"at\":\"t2\"}}";
        assertEquals("进展", SessionSummaryCodec.readRolling(json));
    }

    @Test
    void readRolling_legacyHasNone() {
        assertNull(SessionSummaryCodec.readRolling("{\"summary\":\"交接\",\"at\":\"t1\"}"));
    }

    @Test
    void readRolling_dirtyJsonIsNull() {
        assertNull(SessionSummaryCodec.readRolling("not-json{"));
        assertNull(SessionSummaryCodec.readRolling(null));
        assertNull(SessionSummaryCodec.readRolling(""));
    }

    // ---------- readHandoff ----------

    @Test
    void readHandoff_fromCanonical() {
        assertEquals("交接", SessionSummaryCodec.readHandoff(
                "{\"handoff\":{\"summary\":\"交接\",\"at\":\"t1\"},\"rolling\":{\"summary\":\"进展\"}}"));
    }

    @Test
    void readHandoff_fallsBackToLegacy() {
        assertEquals("交接", SessionSummaryCodec.readHandoff("{\"summary\":\"交接\",\"at\":\"t1\"}"));
    }

    // ---------- withRolling ----------

    @Test
    void withRolling_preservesHandoff() throws Exception {
        String json = SessionSummaryCodec.withRolling(
                "{\"handoff\":{\"summary\":\"交接\",\"at\":\"t1\"}}", "新进展", "t2");
        JsonNode n = parse(json);
        assertEquals("交接", n.path("handoff").path("summary").asText(), "既有 handoff 必须保留");
        assertEquals("新进展", n.path("rolling").path("summary").asText());
        assertEquals("t2", n.path("rolling").path("at").asText());
    }

    @Test
    void withRolling_onLegacyKeepsLegacyKeys() throws Exception {
        String json = SessionSummaryCodec.withRolling(
                "{\"summary\":\"旧交接\",\"at\":\"t1\"}", "新进展", "t2");
        JsonNode n = parse(json);
        assertEquals("新进展", n.path("rolling").path("summary").asText());
        assertEquals("旧交接", n.path("summary").asText(), "legacy 顶层 summary 在 handoff 重写前仍是当前交接，保留");
    }

    @Test
    void withRolling_onDirtyStartsFresh() throws Exception {
        JsonNode n = parse(SessionSummaryCodec.withRolling("not-json{", "进展", "t1"));
        assertEquals("进展", n.path("rolling").path("summary").asText());
    }

    @Test
    void withRolling_overwritesPreviousRolling() throws Exception {
        String json = SessionSummaryCodec.withRolling(
                "{\"rolling\":{\"summary\":\"旧进展\",\"at\":\"t0\"}}", "新进展", "t1");
        assertEquals("新进展", parse(json).path("rolling").path("summary").asText());
    }

    // ---------- withHandoff ----------

    @Test
    void withHandoff_normalizesAndPreservesRolling() throws Exception {
        String json = SessionSummaryCodec.withHandoff(
                "{\"summary\":\"旧格式交接\",\"at\":\"t0\",\"rolling\":{\"summary\":\"进展\"}}",
                "新交接", "t1");
        JsonNode n = parse(json);
        assertEquals("新交接", n.path("handoff").path("summary").asText());
        assertEquals("进展", n.path("rolling").path("summary").asText(), "rolling 不能被交接摘要写覆盖");
    }
}

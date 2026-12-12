package com.afterdesk.modules.conversation.application;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * chat_session.ai_summary JSON 编解码（PRD T7.1 / ticket #12，D19）。
 *
 * <p>canonical 结构：{@code {"handoff":{"summary","at"}, "rolling":{"summary","at"}}} 双 key；
 * 兼容存量 legacy 交接摘要 {@code {"summary","at"}}（readHandoff 回退读取，withRolling 保留）。
 * 脏 JSON / 空串 / null 一律按「无摘要」处理，绝不抛异常——摘要是可选增强，
 * 任何解析失败都不能影响对话主流程。
 */
public final class SessionSummaryCodec {

    private static final ObjectMapper M = new ObjectMapper();

    private SessionSummaryCodec() {}

    /** 读 rolling 摘要文本；canonical 之外（legacy/脏数据/空）返回 null */
    public static String readRolling(String aiSummaryJson) {
        JsonNode rolling = node(aiSummaryJson, "rolling");
        return rolling == null ? null : textOf(rolling, "summary");
    }

    /** 读交接摘要文本：canonical handoff 优先，legacy 顶层 summary 回退 */
    public static String readHandoff(String aiSummaryJson) {
        JsonNode handoff = node(aiSummaryJson, "handoff");
        if (handoff != null) {
            String s = textOf(handoff, "summary");
            if (s != null) return s;
        }
        JsonNode root = parse(aiSummaryJson);
        return root == null ? null : textOf(root, "summary");
    }

    /** 写 rolling 摘要：保留既有 handoff 与 legacy 顶层键，覆盖旧 rolling */
    public static String withRolling(String aiSummaryJson, String rollingSummary, String at) {
        ObjectNode root = mutable(aiSummaryJson);
        ObjectNode rolling = M.createObjectNode();
        rolling.put("summary", rollingSummary);
        rolling.put("at", at);
        root.set("rolling", rolling);
        return root.toString();
    }

    /** 写交接摘要：归一为 canonical handoff，保留既有 rolling，legacy 顶层 summary 由 handoff 取代 */
    public static String withHandoff(String aiSummaryJson, String summary, String at) {
        JsonNode old = parse(aiSummaryJson);
        ObjectNode root = M.createObjectNode();
        ObjectNode handoff = M.createObjectNode();
        handoff.put("summary", summary);
        handoff.put("at", at);
        root.set("handoff", handoff);
        if (old != null && old.has("rolling") && old.get("rolling").isObject()) {
            root.set("rolling", old.get("rolling").deepCopy());
        }
        return root.toString();
    }

    private static JsonNode node(String json, String key) {
        JsonNode root = parse(json);
        if (root == null || !root.has(key) || !root.get(key).isObject()) return null;
        JsonNode n = root.get(key).get("summary");
        return (n == null || n.isNull()) ? null : root.get(key);
    }

    private static String textOf(JsonNode parent, String key) {
        JsonNode n = parent.get(key);
        return n == null || n.isNull() ? null : n.asText();
    }

    private static JsonNode parse(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            return M.readTree(json);
        } catch (Exception e) {
            return null;
        }
    }

    private static ObjectNode mutable(String json) {
        JsonNode root = parse(json);
        return root instanceof ObjectNode obj ? obj : M.createObjectNode();
    }
}

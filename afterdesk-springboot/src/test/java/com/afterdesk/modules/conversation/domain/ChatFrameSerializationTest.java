package com.afterdesk.modules.conversation.domain;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ChatFrame 线格式回归网（ticket #06 / T2.3）。
 *
 * 期望侧是<b>独立事实源</b>：按旧 {@code WsFrames.of} + put 的手拼 Map 结构逐字段列出，
 * 与实现解耦防同义反复。断言三点：① type 字面量与旧 WsFrameType 常量一致；
 * ② ts 存在且为数字；③ 除 ts 外键集合与旧帧<b>完全一致</b>（null 字段必须缺省，
 * 对应旧 Map 不 put null 键的行为——多键少键都会破坏前端兼容）。
 *
 * 前端解析见 ChatView.vue / AgentDesk.vue / ChatStream.vue，帧语义不改（PRD D23/R2）。
 */
class ChatFrameSerializationTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 旧线格式事实源：{type, ...kv}（ts 由实现动态填，单独断言） */
    private static Map<String, Object> legacy(String type, Object... kv) {
        var m = new java.util.LinkedHashMap<String, Object>();
        m.put("type", type);
        for (int i = 0; i < kv.length; i += 2) {
            if (kv[i + 1] != null) m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    private static void assertWire(ChatFrame frame, Map<String, Object> expected) {
        JsonNode node = MAPPER.valueToTree(frame);
        assertEquals(expected.get("type"), text(node, "type"), "type 字面量必须与旧常量一致");
        assertTrue(node.has("ts") && node.get("ts").isNumber(), "ts 必须存在且为数字");

        var actualKeys = new TreeSet<String>();
        node.fieldNames().forEachRemaining(actualKeys::add);
        actualKeys.remove("ts");
        assertEquals(new TreeSet<>(expected.keySet()), actualKeys,
                "键集合必须与旧帧完全一致（null 字段缺省，不得多键少键）");

        expected.forEach((k, v) -> assertEquals(MAPPER.valueToTree(v), node.get(k), "字段 " + k + " 值不一致"));
    }

    private static String text(JsonNode node, String field) {
        JsonNode n = node.get(field);
        return n == null ? null : n.asText();
    }

    @Test
    void ready() {
        assertWire(ChatFrame.ready(1L, "USER"),
                legacy("READY", "userId", 1L, "role", "USER"));
    }

    @Test
    void ack() {
        assertWire(ChatFrame.ack("c-1", 7L),
                legacy("ACK", "clientMsgId", "c-1", "sessionId", 7L));
    }

    @Test
    void aiDelta() {
        assertWire(ChatFrame.aiDelta("您好"),
                legacy("AI_DELTA", "delta", "您好"));
    }

    @Test
    void aiDone_full() {
        var citations = List.<Map<String, Object>>of(Map.of("index", 1, "docTitle", "政策"));
        assertWire(ChatFrame.aiDone(42L, 7L, "答案", citations, 123, null),
                legacy("AI_DONE", "messageId", 42L, "sessionId", 7L, "content", "答案",
                        "citations", citations, "latencyMs", 123));
    }

    @Test
    void aiDone_degraded_hasNoLatency() {
        assertWire(ChatFrame.aiDone(43L, 7L, "服务暂时不可用", List.of(), null, true),
                legacy("AI_DONE", "messageId", 43L, "sessionId", 7L, "content", "服务暂时不可用",
                        "citations", List.of(), "degraded", true));
    }

    @Test
    void toolCall_running() {
        var args = Map.<String, Object>of("orderNo", "A001");
        assertWire(ChatFrame.toolCallRunning("queryOrder", args),
                legacy("TOOL_CALL", "tool", "queryOrder", "status", "running", "args", args));
    }

    @Test
    void toolCall_done_hasNoArgs() {
        assertWire(ChatFrame.toolCallDone("queryOrder", 55L, "查询结果…"),
                legacy("TOOL_CALL", "tool", "queryOrder", "status", "done", "costMs", 55L, "result", "查询结果…"));
    }

    @Test
    void approval() {
        var args = Map.<String, Object>of("orderNo", "A001", "type", "REFUND");
        assertWire(ChatFrame.approval("AP20260001", "submitAfterSaleRequest", args, "2026-12-12T15:00:00"),
                legacy("APPROVAL", "approvalNo", "AP20260001", "tool", "submitAfterSaleRequest",
                        "args", args, "expireAt", "2026-12-12T15:00:00"));
    }

    @Test
    void approvalResult_approved() {
        var result = Map.<String, Object>of("ticketNo", "T001");
        assertWire(ChatFrame.approvalResult("AP20260001", "APPROVED", "已创建售后工单 T001", result),
                legacy("APPROVAL_RESULT", "approvalNo", "AP20260001", "status", "APPROVED",
                        "notice", "已创建售后工单 T001", "result", result));
    }

    @Test
    void approvalResult_rejected_hasNoResult() {
        assertWire(ChatFrame.approvalResult("AP20260001", "REJECTED", "已取消本次售后申请", null),
                legacy("APPROVAL_RESULT", "approvalNo", "AP20260001", "status", "REJECTED",
                        "notice", "已取消本次售后申请"));
    }

    @Test
    void queueStatus_withPriority() {
        assertWire(ChatFrame.queueStatus(3, "退款问题", 50),
                legacy("QUEUE_STATUS", "position", 3, "reason", "退款问题", "priority", 50));
    }

    @Test
    void queueStatus_withoutPriority() {
        assertWire(ChatFrame.queueStatus(2, "退款问题", null),
                legacy("QUEUE_STATUS", "position", 2, "reason", "退款问题"));
    }

    @Test
    void queueCanceled() {
        assertWire(ChatFrame.queueCanceled(), legacy("QUEUE_CANCELED"));
    }

    @Test
    void agentJoined() {
        assertWire(ChatFrame.agentJoined(9L, "小坐"),
                legacy("AGENT_JOINED", "agentId", 9L, "agentName", "小坐"));
    }

    @Test
    void agentMessage_relayToAgent() {
        assertWire(ChatFrame.agentMessage(7L, "USER", "帮我退款", 1L),
                legacy("AGENT_MESSAGE", "sessionId", 7L, "from", "USER", "content", "帮我退款", "userId", 1L));
    }

    @Test
    void agentMessage_contentOnly() {
        assertWire(ChatFrame.agentMessage("坐席回复内容"),
                legacy("AGENT_MESSAGE", "content", "坐席回复内容"));
    }

    @Test
    void sessionClosed() {
        assertWire(ChatFrame.sessionClosed(7L, "agent"),
                legacy("SESSION_CLOSED", "sessionId", 7L, "by", "agent"));
    }

    @Test
    void sessionReopened_withAndWithoutSessionId() {
        assertWire(ChatFrame.sessionReopened(), legacy("SESSION_REOPENED"));
        assertWire(ChatFrame.sessionReopened(7L), legacy("SESSION_REOPENED", "sessionId", 7L));
    }

    @Test
    void sessionSummary() {
        assertWire(ChatFrame.sessionSummary(7L, "三句话总结"),
                legacy("SESSION_SUMMARY", "sessionId", 7L, "summary", "三句话总结"));
    }

    @Test
    void queueChanged() {
        assertWire(ChatFrame.queueChanged("2026-12-12T15:04:24"),
                legacy("QUEUE_CHANGED", "at", "2026-12-12T15:04:24"));
    }

    @Test
    void agentLeft_withAndWithoutBy() {
        assertWire(ChatFrame.agentLeft(7L, null), legacy("AGENT_LEFT", "sessionId", 7L));
        assertWire(ChatFrame.agentLeft(7L, "user"), legacy("AGENT_LEFT", "sessionId", 7L, "by", "user"));
    }

    @Test
    void pong() {
        assertWire(ChatFrame.pong(), legacy("PONG"));
    }

    @Test
    void error() {
        assertWire(ChatFrame.error(40000, "未知帧类型：X"),
                legacy("ERROR", "code", 40000, "message", "未知帧类型：X"));
    }

    @Test
    void frameCount_matchesLegacyConstants() {
        // 对照旧 WsFrameType 的 18 个常量：sealed 层级必须正好 18 个 record，防增帧漏帧
        Class<?>[] permitted = ChatFrame.class.getPermittedSubclasses();
        assertEquals(18, permitted.length,
                "ChatFrame 必须对照 WsFrameType 的 18 个帧常量一一对应");
    }
}

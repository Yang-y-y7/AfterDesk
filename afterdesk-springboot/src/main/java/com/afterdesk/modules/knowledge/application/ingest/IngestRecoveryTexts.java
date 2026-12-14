package com.afterdesk.modules.knowledge.application.ingest;

/**
 * 摄取失败文案的唯一来源（ticket #11b / T6.2「错误文案两套统一」）：
 * 过去 KbIngestService（解析时写友好中文）与 KbIngestRecoverer（重试耗尽覆盖英文根因）
 * 两套口径，同一篇文档的 parse_error 会被写两次且不一致——现在两边都走这里。
 */
public final class IngestRecoveryTexts {

    /** 文档已被删除时死信消费者的占位说明 */
    public static final String DOCUMENT_DELETED = "文档已删除";

    private IngestRecoveryTexts() {
    }

    /** 取异常链最根部的原因（Recoverer 拿到的 cause 是重试包装后的链） */
    public static String rootMessage(Throwable e) {
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        return root.getMessage() == null ? root.getClass().getSimpleName() : root.getMessage();
    }

    /** parse_error 列宽保护 */
    public static String trim480(String s) {
        if (s == null) return null;
        return s.length() > 480 ? s.substring(0, 480) : s;
    }

    /** 把 Tika / IO 的英文异常翻成能看懂的中文原因；原始异常仍写日志（与 KbIngestService 解析时同一口径） */
    public static String friendlyError(Throwable e) {
        return friendlyError(e == null ? null : e.getMessage());
    }

    /** 同上，接受字符串形态的原因（Recoverer 从异常链提取的 rootMessage） */
    public static String friendlyError(String rawMessage) {
        String msg = String.valueOf(rawMessage);
        if (msg.contains("源文件不存在")) return msg;
        if (msg.contains("文档没有可读取的来源")) return msg;
        if (msg.contains("no content") || msg.contains("文档解析后没有可索引的内容")) return "文档解析后没有可索引的内容";
        if (msg.contains("Length to read") || msg.contains("Unexpected end") || msg.contains("Truncated")) {
            return "文件内容不完整或格式不受支持，请检查文件是否损坏";
        }
        if (msg.contains("Password") || msg.contains("encrypted")) return "文档已加密，请去除密码后再上传";
        return "文档解析失败，请确认文件格式与内容是否正常";
    }
}

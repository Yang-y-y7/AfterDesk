package com.afterdesk.modules.conversation.application.reply;

import java.util.List;
import java.util.Map;

/**
 * 一次回复的输出：完整答案、引用列表、实际生成答复的提示词 key。
 *
 * <p>promptKey 用于 AI 行 prompt_version 的语义化落库（修正「固定记录主提示词版本」的偏离）：
 * 专家档记录实际命中的专家提示词（query-expert 等），落库时经 PromptRegistry 换成版本号；
 * 脚本档固定话术、错误兜底文案、回声模式均为代码生成，落 null——不冒用任何提示词版本。
 */
public record ReplyResult(String text, List<Map<String, Object>> citations, String promptKey) {
    public static ReplyResult of(String text) {
        return new ReplyResult(text, List.of(), null);
    }
}

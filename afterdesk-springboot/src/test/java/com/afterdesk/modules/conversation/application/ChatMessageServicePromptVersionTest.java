package com.afterdesk.modules.conversation.application;

import com.afterdesk.modules.conversation.adapter.persistence.ChatMessage;
import com.afterdesk.modules.conversation.adapter.mapper.ChatMessageMapper;
import com.afterdesk.platform.prompt.PromptRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * AI 行 prompt_version 语义修正的落库单测：版本号必须来自答复实际使用的提示词 key，
 * 而非固定记录主提示词。PromptRegistry 用真实 classpath 资源加载（复用路由测试的
 * 反射加载手法），断言值即提示词文件头的真实版本。
 */
class ChatMessageServicePromptVersionTest {

    ChatMessageMapper mapper = Mockito.mock(ChatMessageMapper.class);
    PromptRegistry registry;
    ChatMessageService service;

    @BeforeEach
    void setUp() throws Exception {
        registry = new PromptRegistry();
        var load = PromptRegistry.class.getDeclaredMethod("load");
        load.setAccessible(true);
        load.invoke(registry);
        service = new ChatMessageService(mapper, registry, new ObjectMapper());
        when(mapper.insert(any(ChatMessage.class))).thenReturn(1);
    }

    /** 取本次 append 落库的实体，断言字段 */
    private ChatMessage captured() {
        ArgumentCaptor<ChatMessage> captor = ArgumentCaptor.forClass(ChatMessage.class);
        Mockito.verify(mapper).insert(captor.capture());
        return captor.getValue();
    }

    @Test
    void aiMessageRecordsVersionOfPromptActuallyUsed() {
        service.append(1L, "AI", "答复", null, null, null, "query-expert");
        assertEquals("v1.0", captured().getPromptVersion(), "专家档记录实际命中的提示词版本");
    }

    @Test
    void scriptTierAndFallbackLeavePromptVersionNull() {
        service.append(1L, "AI", "固定话术", null, null, null, null);
        assertNull(captured().getPromptVersion(), "无提示词产物落 NULL，不冒用任何版本");
    }

    @Test
    void nonAiRoleIgnoresPromptKey() {
        service.append(1L, "SYSTEM", "通知", null, null, null, "query-expert");
        assertNull(captured().getPromptVersion(), "非 AI 角色与提示词无关，promptKey 被忽略");
    }
}

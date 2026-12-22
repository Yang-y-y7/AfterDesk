package com.afterdesk.modules.knowledge.api;

/**
 * 知识库上传/文本直传响应（票 06）：从 KbService 内部嵌套 record 提为 api 顶层响应，
 * 字段 id/title/replaced 与 JSON 键保持不变。
 *
 * @param id       文档 id（覆盖上传时为已有文档 id）
 * @param title    最终展示标题
 * @param replaced 是否覆盖了同哈希的已有文档
 */
public record KbUploadResponse(Long id, String title, boolean replaced) {
}

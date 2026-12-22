package com.afterdesk.modules.conversation.domain.port;

import java.io.IOException;

/**
 * WS 连接端口（ticket 02）：application 只依赖本接口完成连接注册/注销与逐连接发送，
 * 不感知 Spring WebSocket 传输类型。
 *
 * <p>实现负责同一底层连接的串行发送与打开状态检查；发送失败不吞异常，由调用点按既有
 * warn/ignore 策略处理。
 */
public interface ClientConnection {

    /** 底层连接标识，用于日志与排障 */
    String id();

    /** 连接当前是否仍打开 */
    boolean isOpen();

    /**
     * 在本连接上发送已序列化文本。
     *
     * @param json 出站帧 JSON
     * @throws IOException 底层发送失败
     */
    void sendText(String json) throws IOException;
}

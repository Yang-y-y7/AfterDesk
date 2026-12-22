package com.afterdesk.modules.trade.api;

import java.time.LocalDateTime;

/**
 * 物流轨迹响应（票 07b）：物流实体的纯标量投影，字段名与 JSON 键对齐旧实体序列化结果。
 */
public record LogisticsTraceResponse(Long id, String orderNo, String carrier, String trackingNo, Integer status,
                                    String currentInfo, String traces, LocalDateTime signedTime,
                                    LocalDateTime updatedAt) {
}

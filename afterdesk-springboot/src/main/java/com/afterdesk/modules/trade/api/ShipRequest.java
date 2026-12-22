package com.afterdesk.modules.trade.api;

import lombok.Data;

/**
 * 发货请求（票 07b）：字段保持原 ShipRequest 不变。
 */
@Data
public class ShipRequest {
    private String carrier;
    private String trackingNo;
}

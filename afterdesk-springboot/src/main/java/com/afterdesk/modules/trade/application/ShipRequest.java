package com.afterdesk.modules.trade.application;

import lombok.Data;

@Data
public class ShipRequest {
    private String carrier;
    private String trackingNo;
}

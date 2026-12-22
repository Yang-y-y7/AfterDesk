package com.afterdesk.modules.trade.api;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 收货地址响应（票 07b）：api 层直接持有对外字段，字段名与 JSON 键保持原 AddressVO 不变，
 * 纯数据不含持久化实体（R2）。
 */
@Data
public class AddressResponse {

    private Long id;
    private Long userId;
    private String receiverName;
    private String receiverPhone;
    private String province;
    private String city;
    private String district;
    private String detailAddress;
    private Integer isDefault;
    private Integer deleted;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}

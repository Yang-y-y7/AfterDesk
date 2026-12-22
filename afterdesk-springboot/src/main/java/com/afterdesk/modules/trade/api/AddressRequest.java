package com.afterdesk.modules.trade.api;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 收货地址新增/修改请求（票 07b）：字段与校验注解保持原 AddressRequest 不变。
 */
@Data
public class AddressRequest {
    @NotBlank
    private String receiverName;
    @NotBlank
    private String receiverPhone;
    private String province;
    private String city;
    private String district;
    @NotBlank
    private String detailAddress;
    private boolean defaultAddress;
}

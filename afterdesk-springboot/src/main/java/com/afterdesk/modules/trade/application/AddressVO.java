package com.afterdesk.modules.trade.application;

import com.afterdesk.modules.trade.adapter.persistence.MallAddress;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 收货地址对外视图（D12）：api 层经它读取地址字段，不触碰 adapter 持久化实体（R2）。
 * 字段与 {@link MallAddress} 逐一对齐（含逻辑删标记 deleted），保证迁移前后接口 JSON 逐字段一致。
 */
@Data
public class AddressVO {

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

    /** 实体 → 视图映射 */
    public static AddressVO of(MallAddress a) {
        AddressVO vo = new AddressVO();
        vo.setId(a.getId());
        vo.setUserId(a.getUserId());
        vo.setReceiverName(a.getReceiverName());
        vo.setReceiverPhone(a.getReceiverPhone());
        vo.setProvince(a.getProvince());
        vo.setCity(a.getCity());
        vo.setDistrict(a.getDistrict());
        vo.setDetailAddress(a.getDetailAddress());
        vo.setIsDefault(a.getIsDefault());
        vo.setDeleted(a.getDeleted());
        vo.setCreatedAt(a.getCreatedAt());
        vo.setUpdatedAt(a.getUpdatedAt());
        return vo;
    }
}

package com.example.fashion.user.domain;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 收货地址（P0-4 / 设计 04 第二部分）。
 */
@Data
public class UserAddress {
    private Long id;
    private Long userId;
    private String receiver;
    private String phone;
    private String province;
    private String city;
    private String district;
    private String detail;
    private Integer isDefault;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    /** 前端展示用的完整地址文本（非表字段） */
    private String fullAddress;
}

package com.example.fashion.merchant.domain;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class Shop {
    private Long id;
    private Long merchantId;
    private String shopName;
    private String description;
    private String logoUrl;
    private String status;
    private LocalDateTime createdAt;
}

package com.example.fashion.product.domain;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class Product {
    private Long id;
    private Long merchantId;
    private Long shopId;
    private String name;
    private String subtitle;
    private String description;
    /** 材质：供商品详情与 AI 顾问 Tool 使用 */
    private String material;
    private BigDecimal price;
    private String category;
    private String colorCode;
    private String season;
    private String status;
    private String auditRemark;
    private String coverUrl;
    private Integer sales;
    /** 下架原因：MANUAL 商家主动 / DISABLE 停业连锁 / null 未下架（04 GAP-5 修复） */
    private String offShelfReason;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}

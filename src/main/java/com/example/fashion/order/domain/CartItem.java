package com.example.fashion.order.domain;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class CartItem {
    private Long id;
    private Long userId;
    private Long productId;
    private Long skuId;
    private Integer quantity;
    private LocalDateTime createdAt;

    /** 联表展示字段 */
    private String productName;
    private String imageUrl;
    private String sizeLabel;
    private BigDecimal price;
    private Integer stock;
    private Integer version;
    private String productStatus;
}

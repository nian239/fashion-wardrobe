package com.example.fashion.order.domain;

import lombok.Data;

import java.math.BigDecimal;

@Data
public class OrderItem {
    private Long id;
    private Long orderId;
    private Long productId;
    private Long skuId;
    private String productName;
    private String sizeLabel;
    private BigDecimal price;
    private Integer quantity;
    private String imageUrl;
}

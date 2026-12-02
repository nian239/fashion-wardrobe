package com.example.fashion.product.domain;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 商品图册条目：一条记录 = 商品的一张图。
 * <p>
 * product.cover_url 仍是列表缩略图与老逻辑的唯一兼容来源，
 * 图册只负责电商式"多图可挑选"，两者通过"设主图"保持一致。
 */
@Data
public class ProductImage {
    private Long id;
    private Long productId;
    private String url;
    private Integer sortOrder;
    private LocalDateTime createdAt;
}

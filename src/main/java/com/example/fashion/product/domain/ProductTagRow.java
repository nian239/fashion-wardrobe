package com.example.fashion.product.domain;

import lombok.Data;

/**
 * 商品-标签联表查询行（批量查标签时避免 N+1）。
 */
@Data
public class ProductTagRow {
    private Long productId;
    private Long id;
    private String type;
    private String name;
    private String code;
    private Integer sortNo;
}

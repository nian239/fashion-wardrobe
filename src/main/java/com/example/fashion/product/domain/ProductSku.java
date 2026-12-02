package com.example.fashion.product.domain;

import lombok.Data;

import java.math.BigDecimal;

@Data
public class ProductSku {
    private Long id;
    private Long productId;
    private String skuCode;
    private String sizeLabel;
    private BigDecimal price;
    private Integer stock;
    /** 乐观锁版本号，扣减库存时作为 CAS 条件 */
    private Integer version;
    /** 是否启用：停用替代删除，保护历史订单（05 FR-3） */
    private Integer enabled;
    /** 关联的结构化尺码规格（非表字段，查询后装配） */
    private SizeSpec sizeSpec;
}

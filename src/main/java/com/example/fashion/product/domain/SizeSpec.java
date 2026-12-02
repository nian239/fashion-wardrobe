package com.example.fashion.product.domain;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 结构化尺码规格：每个 SKU 一行，所有维度均为 min-max 区间（cm）。
 * 这是"身材 ↔ 尺码"硬性过滤的数据基础。
 */
@Data
public class SizeSpec {
    private Long id;
    private Long skuId;
    private BigDecimal chestMin;
    private BigDecimal chestMax;
    private BigDecimal waistMin;
    private BigDecimal waistMax;
    private BigDecimal hipMin;
    private BigDecimal hipMax;
    private BigDecimal shoulderMin;
    private BigDecimal shoulderMax;
    private BigDecimal lengthMin;
    private BigDecimal lengthMax;
}

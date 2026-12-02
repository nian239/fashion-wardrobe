package com.example.fashion.recommend.model;

import java.math.BigDecimal;

/**
 * 单个维度（胸/腰/臀/肩）的比对明细，用于前端展示"为什么是这个尺码"。
 */
public record DimResult(
        String dim,
        String dimLabel,
        BigDecimal body,
        BigDecimal min,
        BigDecimal max,
        String status,
        BigDecimal delta) {
}

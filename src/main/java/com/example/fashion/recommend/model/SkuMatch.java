package com.example.fashion.recommend.model;

import lombok.Data;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * 单个 SKU 的匹配结果（可变对象，供策略链逐步修正分值）。
 */
@Data
public class SkuMatch {
    private Long skuId;
    private String sizeLabel;
    private BigDecimal price;
    private Integer stock;
    private FitStatus fitStatus = FitStatus.SUITABLE;
    private int score = 60;
    private List<DimResult> dims = new ArrayList<>();
    /** 命中的策略编码，便于调试与文档说明 */
    private List<String> appliedStrategies = new ArrayList<>();

    public String getFitLabel() {
        return fitStatus.getLabel();
    }
}

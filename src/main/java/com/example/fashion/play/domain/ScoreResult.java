package com.example.fashion.play.domain;

import lombok.Data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 规则引擎客观分结果：三维分数 + 扣分原因 + 命中标签/商品（供分区筛选） */
@Data
public class ScoreResult {
    private int totalScore;
    private Map<String, Object> dimensionScores = new LinkedHashMap<>();
    private List<String> suggestions = new ArrayList<>();
    private List<Long> itemIds = new ArrayList<>();
    private List<Long> productIds = new ArrayList<>();
    private List<String> colors = new ArrayList<>();
    private String dominantStyle;
    private String dominantOccasion;
    /** 挑战主题校验等附加信息（不参与三维分展示） */
    private Map<String, Object> extras = new LinkedHashMap<>();
}

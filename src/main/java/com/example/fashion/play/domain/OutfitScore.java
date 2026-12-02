package com.example.fashion.play.domain;

import lombok.Data;

import java.time.LocalDateTime;

/** 搭配客观评分：同一 outfit 覆盖更新，唯一来源是规则引擎 */
@Data
public class OutfitScore {
    private Long id;
    private Long outfitId;
    private Long userId;
    private Integer totalScore;
    private String dimensionScores;
    private String suggestions;
    private LocalDateTime scoredAt;
}

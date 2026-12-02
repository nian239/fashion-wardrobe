package com.example.fashion.play.domain;

import lombok.Data;

import java.time.LocalDateTime;

/** 榜单行：客观分 + 搭配快照，作者昵称在 Service 层脱敏 */
@Data
public class RankedOutfitRow {
    private Long scoreId;
    private Long outfitId;
    private Long userId;
    private String nickname;
    private String username;
    private String outfitName;
    private String previewUrl;
    private Integer totalScore;
    private String dimensionScores;
    private String suggestions;
    private LocalDateTime scoredAt;
}

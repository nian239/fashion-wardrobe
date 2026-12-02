package com.example.fashion.play.domain;

import lombok.Data;

import java.time.LocalDateTime;

/** 场景化挑战：attr_requirements 为 JSON 规则（含 threshold / weights / 要求项） */
@Data
public class ChallengeActivity {
    private Long id;
    private String title;
    private String rule;
    private String description;
    private String attrRequirements;
    private String badgeCode;
    /** EASY / NORMAL / HARD */
    private String difficulty;
    private LocalDateTime startAt;
    private LocalDateTime endAt;
    /** DRAFT / ONGOING / ENDED */
    private String status;
}

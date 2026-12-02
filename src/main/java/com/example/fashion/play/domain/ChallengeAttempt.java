package com.example.fashion.play.domain;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class ChallengeAttempt {
    private Long id;
    private Long challengeId;
    private Long userId;
    private String clothingIds;
    private Integer totalScore;
    private Boolean passed;
    private String result;
    private LocalDateTime attemptedAt;
}

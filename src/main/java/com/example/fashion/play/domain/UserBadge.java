package com.example.fashion.play.domain;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class UserBadge {
    private Long id;
    private Long userId;
    private String badgeCode;
    private String source;
    private LocalDateTime grantedAt;
}

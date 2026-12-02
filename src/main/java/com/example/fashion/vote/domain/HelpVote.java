package com.example.fashion.vote.domain;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class HelpVote {
    private Long id;
    private Long userId;
    private String title;
    private String question;
    /** OPEN / CLOSED */
    private String status;
    private LocalDateTime createdAt;
}

package com.example.fashion.vote.domain;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class HelpVoteBallot {
    private Long id;
    private Long voteId;
    private Long optionId;
    private Long userId;
    private String comment;
    private LocalDateTime createdAt;
}

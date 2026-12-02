package com.example.fashion.community.domain;

import lombok.Data;

import java.time.LocalDateTime;

/** 社区评论：无前置审核，举报后可下架。 */
@Data
public class OutfitComment {
    private Long id;
    private Long postId;
    private Long userId;
    private String content;
    private String status;
    private LocalDateTime createdAt;
}

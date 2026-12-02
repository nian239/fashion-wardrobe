package com.example.fashion.community.domain;

import lombok.Data;

import java.time.LocalDateTime;

/** 穿搭社区帖子：对应 outfit_post（第二批补列激活）。 */
@Data
public class OutfitPost {
    private Long id;
    private Long userId;
    private String title;
    private String content;
    private String coverUrl;
    private Long zoneId;
    private String postType;
    private String auditStatus;
    private String rejectReason;
    private String status;
    private Integer likeCount;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}

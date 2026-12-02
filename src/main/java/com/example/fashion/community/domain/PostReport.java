package com.example.fashion.community.domain;

import lombok.Data;

import java.time.LocalDateTime;

/** 社区举报：post_id 与 comment_id 二选一。 */
@Data
public class PostReport {
    private Long id;
    private Long postId;
    private Long commentId;
    private Long userId;
    private String reason;
    private String status;
    private String result;
    private Long handlerId;
    private String remark;
    private LocalDateTime handledAt;
    private LocalDateTime createdAt;
}

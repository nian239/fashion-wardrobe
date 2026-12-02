package com.example.fashion.review.domain;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 订单评价（晒单 / 追评 / 商家回复 / 审核 / 身材快照）。
 * 对应 order_review 表；身材快照存在本表，避免用户改档案后历史聚合口径漂移。
 */
@Data
public class OrderReview {
    private Long id;
    private Long orderId;
    private Long productId;
    private Long userId;
    private Long orderItemId;
    private Integer rating;
    private String content;
    private String images;
    /** 买家秀视频 JSON 数组（最多 2 段） */
    private String videos;
    private String sizeLabel;
    private BigDecimal reviewHeight;
    private BigDecimal reviewWeight;
    private String reviewBodyType;
    private Integer anonymous;
    private String appendContent;
    private LocalDateTime appendAt;
    private String merchantReply;
    private LocalDateTime replyAt;
    private String auditStatus;
    private Integer helpfulCount;
    private LocalDateTime createdAt;
}

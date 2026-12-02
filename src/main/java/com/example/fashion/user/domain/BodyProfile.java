package com.example.fashion.user.domain;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 身材档案：数据仅用于尺码推荐，接口按 userId 做本人权限校验。
 */
@Data
public class BodyProfile {
    private Long id;
    private Long userId;
    private BigDecimal height;
    private BigDecimal weight;
    private BigDecimal bust;
    private BigDecimal waist;
    private BigDecimal hip;
    private BigDecimal shoulder;
    private String bodyType;
    private String fitPreference;
    private LocalDateTime updatedAt;
}

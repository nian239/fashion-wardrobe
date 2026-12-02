package com.example.fashion.zone.domain;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 风格分区：标签的上层分组（聚合规则层），不是商品字段。
 */
@Data
public class StyleZone {
    private Long id;
    private String name;
    private String description;
    /** ENABLED / DISABLED */
    private String status;
    private Integer sortOrder;
    private LocalDateTime createdAt;
}

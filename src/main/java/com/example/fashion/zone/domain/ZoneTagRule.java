package com.example.fashion.zone.domain;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

/**
 * 分区↔标签映射：由管理员维护，商家仍只给商品打标签。
 */
@Data
public class ZoneTagRule {
    @Positive
    private Long zoneId;
    @NotNull
    @Positive
    private Long tagId;
    @Min(0)
    @Max(100)
    private Integer weight;
}

package com.example.fashion.vote.domain;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** 创建投票时的选项入参：来源二选一 PRODUCT / WARDROBE_ITEM */
public record OptionInput(
        @NotBlank @Pattern(regexp = "^(?i)(PRODUCT|WARDROBE_ITEM)$",
                message = "选项来源只能是 PRODUCT 或 WARDROBE_ITEM") String sourceType,
        @NotNull @Positive Long sourceId,
        @Size(max = 100) String optionLabel) {
}

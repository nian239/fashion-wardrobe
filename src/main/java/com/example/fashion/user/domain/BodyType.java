package com.example.fashion.user.domain;

import java.util.Arrays;

/**
 * 身材类型唯一真相源（与品类字典同源思路，TR-2 延伸）。
 * <p>
 * 落库在 user_body_profile.body_type 与 order_review.review_body_type，
 * 展示时只输出脱敏文案（如"梨形"），不暴露评价人身份。
 */
public enum BodyType {

    PEAR("梨形"),
    APPLE("苹果形"),
    HOURGLASS("沙漏形"),
    RECTANGLE("直筒形"),
    INVERTED_TRIANGLE("倒三角");

    private final String name;

    BodyType(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }

    public String getCode() {
        return name();
    }

    /** 归一化：空白返回 null，非法取值返回 null（档案可留空，不抛错） */
    public static String normalize(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        String up = code.trim().toUpperCase();
        return Arrays.stream(values()).anyMatch(b -> b.name().equals(up)) ? up : null;
    }

    /** 展示文案：未知类型回退为原值，空值返回空串 */
    public static String label(String code) {
        if (code == null || code.isBlank()) {
            return "";
        }
        String up = code.trim().toUpperCase();
        for (BodyType b : values()) {
            if (b.name().equals(up)) {
                return b.name;
            }
        }
        return code;
    }
}

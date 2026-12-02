package com.example.fashion.recommend.model;

/**
 * 尺码合身判定结果：硬性过滤的四种输出。
 */
public enum FitStatus {
    SUITABLE("合身"),
    TIGHT("偏紧"),
    LOOSE("偏松"),
    UNWEARABLE("不可穿");

    private final String label;

    FitStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}

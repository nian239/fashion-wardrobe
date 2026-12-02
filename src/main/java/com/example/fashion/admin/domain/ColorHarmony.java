package com.example.fashion.admin.domain;

import lombok.Data;

@Data
public class ColorHarmony {
    private Long id;
    private String colorA;
    private String colorB;
    private Integer harmonyScore;
    private String remark;
}

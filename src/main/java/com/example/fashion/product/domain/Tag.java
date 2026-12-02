package com.example.fashion.product.domain;

import lombok.Data;

@Data
public class Tag {
    private Long id;
    /** STYLE / SEASON / COLOR */
    private String type;
    private String name;
    private String code;
    private Integer sortNo;
}

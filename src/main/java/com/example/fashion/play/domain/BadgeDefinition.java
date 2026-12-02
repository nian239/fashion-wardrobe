package com.example.fashion.play.domain;

import lombok.Data;

/** 徽章图鉴定义：只是既有收藏/衣橱之上的包装层，不新增收藏体系 */
@Data
public class BadgeDefinition {
    private String code;
    private String name;
    private String description;
    private String iconKey;
    /** CHALLENGE / RANKING / COLLECTION / WARDROBE / COMMUNITY */
    private String criteriaType;
    private Integer criteriaValue;
}

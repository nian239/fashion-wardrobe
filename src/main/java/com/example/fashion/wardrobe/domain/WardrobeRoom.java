package com.example.fashion.wardrobe.domain;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class WardrobeRoom {
    private Long id;
    /** USER / GUEST */
    private String ownerType;
    private String ownerId;
    private String roomName;
    private Long styleTagId;
    private String coverUrl;
    private Integer sortNo;
    private LocalDateTime createdAt;
    /** 非表字段：房间内衣物数量，列表页展示用 */
    private Integer itemCount;
}

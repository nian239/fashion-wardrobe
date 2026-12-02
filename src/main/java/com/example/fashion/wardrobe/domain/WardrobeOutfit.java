package com.example.fashion.wardrobe.domain;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
public class WardrobeOutfit {
    private Long id;
    private String ownerType;
    private String ownerId;
    private Long roomId;
    private Long topItemId;
    private Long bottomItemId;
    /** 连衣裙（占上装区，下装必须为空；与 top_item_id 冗余镜像，06 新增） */
    private Long dressItemId;
    /** 鞋（缺件补齐 / 今天穿什么用，06 新增） */
    private Long shoesItemId;
    private Long bagItemId;
    /** JSON 数组字符串，存首饰类 itemId 列表 */
    private String accessoryItemIds;
    private String outfitName;
    private String previewUrl;
    private LocalDateTime createdAt;

    /** 非表字段：返回给前端的首饰 ID 列表与拼图信息 */
    private List<Long> accessoryIds;
    private List<WardrobeItem> items;
}

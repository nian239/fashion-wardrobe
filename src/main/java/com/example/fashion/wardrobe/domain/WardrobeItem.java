package com.example.fashion.wardrobe.domain;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 衣橱衣物（"我的资产"）：由订单确认收货自动入库（source=ORDER），或用户手动录入（source=MANUAL）。
 * 与"想买收藏"（user_wishlist）是两张独立的表：前者是"我已经拥有的"，后者是"我还没有但想要的"。
 * <p>
 * product_id 可为空：线下购买/非本平台的衣物没有对应商品；颜色统一落在 color_code，
 * 因此颜色协调计算不再需要 join product。
 */
@Data
public class WardrobeItem {

    /** 在穿 */
    public static final String STATUS_ACTIVE = "ACTIVE";
    /** 已淘汰（不进推荐，保留统计） */
    public static final String STATUS_RETIRED = "RETIRED";
    /** 订单自动入库 */
    public static final String SOURCE_ORDER = "ORDER";
    /** 手动录入 / 标记已拥有 */
    public static final String SOURCE_MANUAL = "MANUAL";
    /** 连衣裙：可以单独充当一套搭配（放进上装区，下装区留空） */
    public static final String CATEGORY_DRESS = "DRESS";

    private Long id;
    private String ownerType;
    private String ownerId;
    /** 来源商品ID：订单入库/标记已拥有时有值，纯手动录入为 null */
    private Long productId;
    /** 场景分组ID（通勤/约会/度假），可为空 */
    private Long roomId;
    /** 来源订单ID（source=ORDER 时填写） */
    private Long orderId;
    /** 来源订单明细ID，订单入库幂等去重键 */
    private Long orderItemId;
    /** 衣物名称，如"米色羊毛大衣" */
    private String name;
    /** TOP/BOTTOM/OUTER/DRESS/SHOES/BAG/ACCESSORY */
    private String category;
    /** 主色编码，与 color_harmony 关联 */
    private String colorCode;
    /** SPRING/SUMMER/AUTUMN/WINTER/ALL */
    private String season;
    /** THIN/MEDIUM/THICK */
    private String thickness;
    /** COMMUTE/CASUAL/DATE/SPORT/FORMAL */
    private String occasion;
    /** 图片，为空时前端用主色块 + 品类首字占位 */
    private String imageUrl;
    /** 尺码标签 */
    private String sizeLabel;
    /** ORDER / MANUAL */
    private String source;
    /** ACTIVE / RETIRED */
    private String status;
    /** 入手价（衣橱洞察 cost-per-wear 的分子，06 新增） */
    private java.math.BigDecimal purchasePrice;
    /** 入手日期（06 新增） */
    private java.time.LocalDate purchaseDate;
    /** 穿着次数（冗余计数，wear_record 写入时累加，06 新增） */
    private Integer wearCount;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}

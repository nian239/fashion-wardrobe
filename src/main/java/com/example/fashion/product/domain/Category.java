package com.example.fashion.product.domain;

import com.example.fashion.common.BizException;

import java.util.Arrays;
import java.util.List;

/**
 * 品类唯一真相源（TR-2）。
 * <p>
 * 全站品类只有这 7 个取值，后端所有校验/命名一律走本枚举：
 * 商品发布与编辑、衣橱衣物录入、搭配分区、缺件补齐、商家主营类目、
 * {@code /api/products/meta} 的品类字典。前端展示优先走 meta 接口拉取的字典，
 * {@code UI.CATEGORY} 仅作同步兜底。
 * <p>
 * 连衣裙（DRESS）可单独充当一套搭配：占上装区时，下装区必须为空。
 */
public enum Category {

    TOP("上装"),
    BOTTOM("下装"),
    OUTER("外套"),
    DRESS("连衣裙"),
    SHOES("鞋"),
    BAG("包袋"),
    ACCESSORY("配饰");

    private final String name;

    Category(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }

    /** 品类码（= name()），持久化与前端筛选都用它 */
    public String getCode() {
        return name();
    }

    /** 非法品类抛 40000，避免各处硬编码校验规则不一致 */
    public static Category fromCode(String code) {
        if (code == null || code.isBlank()) {
            throw new BizException("请指定品类（" + codes() + "）");
        }
        String up = code.trim().toUpperCase();
        for (Category c : values()) {
            if (c.name().equals(up)) {
                return c;
            }
        }
        throw new BizException("品类必须是 " + codes() + " 之一");
    }

    /** 归一化：空白返回 null，非法取值抛 40000（不抛"必须指定品类"） */
    public static Category fromCodeOrNull(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        return fromCode(code);
    }

    /** 归一化并取品类码（空白返回 null） */
    public static String normalize(String code) {
        Category c = fromCodeOrNull(code);
        return c == null ? null : c.getCode();
    }

    /** 是否为合法品类码 */
    public static boolean isValid(String code) {
        if (code == null || code.isBlank()) {
            return false;
        }
        String up = code.trim().toUpperCase();
        return Arrays.stream(values()).anyMatch(c -> c.name().equals(up));
    }

    /** 品类码集合（提示文案用） */
    public static List<String> codes() {
        return Arrays.stream(values()).map(Category::name).toList();
    }

    /** 品类码 → 中文名；未知返回原值 */
    public static String label(String code) {
        if (code == null) {
            return "未分类";
        }
        for (Category c : values()) {
            if (c.name().equals(code.trim().toUpperCase())) {
                return c.name;
            }
        }
        return code;
    }

    /** 上装区可放的品类：普通上装 + 连衣裙（连衣裙整体承担上下身） */
    public static boolean inTopZone(String code) {
        return TOP.getCode().equals(code) || DRESS.getCode().equals(code);
    }

    /**
     * 买家评价是否需要展示身材快照（身高/体重/体型）。
     * <p>
     * 服饰类（上装/下装/外套/连衣裙）的尺码是相对值，同样一件 M 码对不同身高体重的上身效果完全不同，
     * 所以晒单默认展示「头像 + 昵称 + 身高 + 体重」，供后来买家做决策参考。
     * 鞋（标准鞋码）、包袋与配饰（均码/固定尺寸）的身材信息与穿着效果无关，评价里不展示。
     */
    public static boolean needsBodyReference(String code) {
        return TOP.getCode().equals(code) || BOTTOM.getCode().equals(code)
                || OUTER.getCode().equals(code) || DRESS.getCode().equals(code);
    }
}

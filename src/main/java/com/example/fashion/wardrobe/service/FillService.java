package com.example.fashion.wardrobe.service;

import com.example.fashion.admin.repository.ColorHarmonyMapper;
import com.example.fashion.common.BizException;
import com.example.fashion.common.UserContext;
import com.example.fashion.product.domain.Category;
import com.example.fashion.product.domain.Product;
import com.example.fashion.product.repository.ProductMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 缺件补齐：以当前搭配的"空缺区"为上下文，从商城在售商品里找同品类候选。
 * <p>
 * 与 {@link MatchService} 的分工：搭配只从"我的衣物"出（自有资产），
 * 缺件才去商库按品类补齐——这是"衣橱 → 下单"的商业闭环。
 * <p>
 * 排序与搭配一致：锚色协调分（默认取上下文搭配/衣橱高频色）+ 当季加权，降序取前 N。
 * 本服务只读商品，不写衣橱。
 */
@Service
public class FillService {

    private static final int MAX_SCAN = 200;
    private static final int DEFAULT_SIZE = 10;

    private final ProductMapper productMapper;
    private final ColorHarmonyMapper colorHarmonyMapper;
    private final StylePreferenceService stylePreferenceService;

    public FillService(ProductMapper productMapper, ColorHarmonyMapper colorHarmonyMapper,
                       StylePreferenceService stylePreferenceService) {
        this.productMapper = productMapper;
        this.colorHarmonyMapper = colorHarmonyMapper;
        this.stylePreferenceService = stylePreferenceService;
    }

    /**
     * @param category 空缺区品类（必填）
     * @param color    锚色（可选，前端从当前搭配已有单品的 colorCode 取）
     * @param size     期望条数
     */
    public Map<String, Object> fillCandidates(String category, String color, int size) {
        String cat = WardrobeService.requireCategory(category);
        if (UserContext.userId() == null) {
            throw BizException.unauthorized("请先登录");
        }
        int limit = Math.min(Math.max(size <= 0 ? DEFAULT_SIZE : size, 1), 20);
        String anchorColor = (color == null || color.isBlank()) ? null : color.trim().toLowerCase();
        String season = currentSeason();

        List<Product> products = productMapper.search("ON_SALE", cat, null, null, null,
                null, null, null, null, null, MAX_SCAN, 0);

        List<Map<String, Object>> scored = new ArrayList<>();
        for (Product p : products) {
            int harmony = anchorColor == null ? 50 : harmony(anchorColor, p.getColorCode());
            int seasonBonus = seasonBonus(p.getSeason(), season);
            int prefBonus = stylePreferenceService.bonus(p.getColorCode(), p.getCategory());
            int total = Math.max(0, Math.min(100, harmony + seasonBonus + prefBonus));

            Map<String, Object> view = new LinkedHashMap<>();
            view.put("productId", p.getId());
            view.put("name", p.getName());
            view.put("subtitle", p.getSubtitle());
            view.put("price", p.getPrice());
            view.put("coverUrl", p.getCoverUrl());
            view.put("category", p.getCategory());
            view.put("colorCode", p.getColorCode());
            view.put("season", p.getSeason());
            view.put("harmonyScore", harmony);
            view.put("seasonBonus", seasonBonus);
            view.put("stylePreferenceBonus", prefBonus);
            view.put("sortScore", total);
            view.put("reason", anchorColor == null
                    ? "补齐一件" + categoryLabel(cat) + "，本季优先"
                    : "与" + WardrobeService.colorName(anchorColor) + "的协调度 " + harmony);
            scored.add(view);
        }
        scored.sort(Comparator
                .comparing((Map<String, Object> m) -> (Integer) m.get("sortScore"), Comparator.reverseOrder())
                .thenComparing(m -> (Long) m.get("productId"), Comparator.reverseOrder()));

        List<Map<String, Object>> page = scored.size() > limit ? scored.subList(0, limit) : scored;

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("list", new ArrayList<>(page));
        data.put("nextCursor", null);
        data.put("anchorColor", anchorColor);
        data.put("category", cat);
        data.put("season", season);
        data.put("toolTip", "这些是商城里你还没有的单品，点击可去详情下单");
        return data;
    }

    private int harmony(String a, String b) {
        if (a == null || b == null) {
            return 50;
        }
        if (a.equalsIgnoreCase(b)) {
            return 86;
        }
        Integer score = colorHarmonyMapper.findScore(a, b);
        return score == null ? 50 : score;
    }

    private int seasonBonus(String productSeason, String current) {
        if (productSeason == null) {
            return 0;
        }
        if ("ALL".equalsIgnoreCase(productSeason)) {
            return 4;
        }
        return productSeason.equalsIgnoreCase(current) ? 6 : 0;
    }

    private String currentSeason() {
        int m = LocalDate.now().getMonthValue();
        if (m >= 3 && m <= 5) {
            return "SPRING";
        }
        if (m >= 6 && m <= 8) {
            return "SUMMER";
        }
        if (m >= 9 && m <= 11) {
            return "AUTUMN";
        }
        return "WINTER";
    }

    private String categoryLabel(String category) {
        return Category.label(category);
    }
}

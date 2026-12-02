package com.example.fashion.recommend.service;

import com.example.fashion.admin.repository.ColorHarmonyMapper;
import com.example.fashion.common.BizException;
import com.example.fashion.common.UserContext;
import com.example.fashion.product.domain.Product;
import com.example.fashion.product.repository.ProductMapper;
import com.example.fashion.order.repository.CartMapper;
import com.example.fashion.wardrobe.service.StylePreferenceService;
import com.example.fashion.wardrobe.service.WardrobeService;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** P2-1 AI 造型师（纯规则版）：颜色协调矩阵 + 品类补齐 + 当季加权，零外部 API */
@Service
public class StylistService {

    private final ProductMapper productMapper;
    private final CartMapper cartMapper;
    private final ColorHarmonyMapper colorHarmonyMapper;
    private final StylePreferenceService stylePreferenceService;

    public StylistService(ProductMapper productMapper, CartMapper cartMapper,
                          ColorHarmonyMapper colorHarmonyMapper, StylePreferenceService stylePreferenceService) {
        this.productMapper = productMapper;
        this.cartMapper = cartMapper;
        this.colorHarmonyMapper = colorHarmonyMapper;
        this.stylePreferenceService = stylePreferenceService;
    }

    public Map<String, Object> suggest(Long productId, int limit) {
        Product anchor = productMapper.findById(productId);
        if (anchor == null || !"ON_SALE".equals(anchor.getStatus())) {
            throw BizException.notFound("商品不存在或已下架");
        }
        int size = Math.max(1, Math.min(limit, 8));
        String cat = anchor.getCategory();
        List<String> targets;
        if ("DRESS".equals(cat)) {
            targets = List.of("SHOES", "BAG", "ACCESSORY");
        } else if (List.of("TOP", "BOTTOM", "OUTER").contains(cat)) {
            targets = List.of("SHOES", "BAG", "ACCESSORY");
        } else {
            targets = List.of("TOP", "BOTTOM");
        }
        Set<Long> inCart = UserContext.role() != null && "USER".equals(UserContext.role())
                ? cartMapper.listByUser(UserContext.userId()).stream()
                    .map(i -> i.getProductId()).collect(Collectors.toSet()) : Set.of();
        String season = currentSeason();
        List<Map<String, Object>> picked = new ArrayList<>();
        for (String target : targets) {
            List<Product> candidates = productMapper.search("ON_SALE", target, null, null, null,
                    null, null, null, null, null, 80, 0).stream()
                    .filter(p -> !p.getId().equals(anchor.getId()))
                    .filter(p -> !inCart.contains(p.getId()))
                    .toList();
            List<Map<String, Object>> scored = new ArrayList<>();
            for (Product p : candidates) {
                int harmony = harmony(anchor.getColorCode(), p.getColorCode());
                int seasonBonus = seasonBonus(p.getSeason(), season);
                int prefBonus = "USER".equals(UserContext.role())
                        ? stylePreferenceService.bonus(p.getColorCode(), p.getCategory()) : 0;
                int score = Math.max(0, Math.min(100, harmony + seasonBonus + prefBonus));
                Map<String, Object> view = new LinkedHashMap<>();
                view.put("productId", p.getId());
                view.put("name", p.getName());
                view.put("category", p.getCategory());
                view.put("colorCode", p.getColorCode());
                view.put("price", p.getPrice());
                view.put("coverUrl", p.getCoverUrl());
                view.put("score", score);
                view.put("reason", "与" + WardrobeService.colorName(anchor.getColorCode()) + "协调，适合搭配"
                        + WardrobeService.colorName(p.getColorCode()));
                scored.add(view);
            }
            scored.sort(Comparator.comparingInt((Map<String, Object> m) -> (Integer) m.get("score")).reversed()
                    .thenComparing(m -> (Long) m.get("productId")));
            picked.addAll(scored.size() > size ? scored.subList(0, size) : scored);
        }
        double overall = picked.stream().mapToInt(m -> (Integer) m.get("score")).average().orElse(0);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("anchor", Map.of("productId", anchor.getId(), "name", anchor.getName(),
                "category", cat, "colorCode", anchor.getColorCode() == null ? "" : anchor.getColorCode()));
        data.put("targets", targets);
        data.put("items", picked);
        data.put("overallScore", Math.round(overall));
        return data;
    }

    /** 购物车存的是 skuId，这里按 sku→product 反查，避免误排除 */
    /** 玩法层打分引擎复用：color_harmony 双向协调分，规则与造型师完全一致 */
    public int colorHarmony(String a, String b) {
        return harmony(a, b);
    }

    /** 玩法层打分引擎复用：当季加成（ALL=4 / 当季=6 / 其他=0） */
    public int seasonFit(String itemSeason) {
        return seasonBonus(itemSeason, currentSeason());
    }

    /** 玩法层展示用：当前季节编码 */
    public String seasonCode() {
        return currentSeason();
    }

    private int harmony(String a, String b) {
        if (a == null || b == null || a.isBlank() || b.isBlank()) return 50;
        if (a.equalsIgnoreCase(b)) return 86;
        Integer score = colorHarmonyMapper.findScore(a.toLowerCase(), b.toLowerCase());
        return score == null ? 50 : score;
    }

    private int seasonBonus(String s, String season) {
        if (s == null) return 0;
        if ("ALL".equals(s)) return 4;
        return s.equalsIgnoreCase(season) ? 6 : 0;
    }

    private String currentSeason() {
        int month = LocalDate.now().getMonthValue();
        if (month >= 3 && month <= 5) return "SPRING";
        if (month >= 6 && month <= 8) return "SUMMER";
        if (month >= 9 && month <= 11) return "AUTUMN";
        return "WINTER";
    }
}

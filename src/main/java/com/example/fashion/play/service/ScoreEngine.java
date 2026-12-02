package com.example.fashion.play.service;

import com.example.fashion.common.BizException;
import com.example.fashion.play.domain.ScoreResult;
import com.example.fashion.product.domain.ProductTagRow;
import com.example.fashion.product.repository.TagMapper;
import com.example.fashion.recommend.service.StylistService;
import com.example.fashion.wardrobe.domain.WardrobeItem;
import com.example.fashion.wardrobe.repository.WardrobeItemMapper;
import com.example.fashion.wardrobe.service.WardrobeService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 玩法层客观打分引擎：复用 AI 造型师的 color_harmony 规则与当季加成，
 * 只产出三维客观分与扣分文案；社区点赞/投票永不进入此分数。
 */
@Service
public class ScoreEngine {

    private final WardrobeItemMapper itemMapper;
    private final TagMapper tagMapper;
    private final StylistService stylistService;
    private final ObjectMapper objectMapper;

    public ScoreEngine(WardrobeItemMapper itemMapper, TagMapper tagMapper,
                       StylistService stylistService, ObjectMapper objectMapper) {
        this.itemMapper = itemMapper;
        this.tagMapper = tagMapper;
        this.stylistService = stylistService;
        this.objectMapper = objectMapper;
    }

    /** 按衣橱衣物 ID 打分；requirements 可为空，挑战场景传入 attr_requirements */
    @SuppressWarnings("unchecked")
    public ScoreResult score(List<Long> itemIds, Map<String, Object> requirements) {
        List<Long> ids = new ArrayList<>();
        if (itemIds != null) {
            for (Long id : itemIds) {
                if (id != null && !ids.contains(id)) ids.add(id);
            }
        }
        if (ids.isEmpty()) {
            throw new BizException("请至少选择一件衣物");
        }
        List<WardrobeItem> items = itemMapper.listByIds(ids);
        if (items.isEmpty()) {
            throw new BizException("衣物不存在");
        }

        Map<String, Integer> styleCount = new LinkedHashMap<>();
        Map<String, String> styleName = new LinkedHashMap<>();
        List<Long> productIds = new ArrayList<>();
        for (WardrobeItem item : items) {
            if (item.getProductId() != null) productIds.add(item.getProductId());
        }
        if (!productIds.isEmpty()) {
            for (ProductTagRow row : tagMapper.findByProductIds(productIds)) {
                if (!"STYLE".equals(row.getType()) || row.getCode() == null) continue;
                styleCount.merge(row.getCode(), 1, Integer::sum);
                styleName.putIfAbsent(row.getCode(), row.getName());
            }
        }

        ScoreResult result = new ScoreResult();
        result.setItemIds(ids);
        result.setProductIds(productIds);
        result.setColors(items.stream().map(WardrobeItem::getColorCode)
                .filter(c -> c != null && !c.isBlank()).toList());
        result.setDominantStyle(dominant(styleCount));
        result.setDominantOccasion(dominant(countField(items, WardrobeItem::getOccasion)));

        int style = styleScore(items, styleCount, styleName, result.getSuggestions());
        int color = colorScore(items, result.getSuggestions());
        int occasion = occasionScore(items, result.getSuggestions());

        Map<String, Object> weights = requirements == null ? null : (Map<String, Object>) requirements.get("weights");
        int ws = weight(weights, "STYLE", 30);
        int wc = weight(weights, "COLOR", 40);
        int wo = weight(weights, "OCCASION", 30);
        int total = ws + wc + wo;
        int totalScore = clamp((int) Math.round((style * ws + color * wc + occasion * wo) / (double) total));

        Map<String, Object> dims = new LinkedHashMap<>();
        dims.put("STYLE", dimension(style, ws, "风格一致性"));
        dims.put("COLOR", dimension(color, wc, "色彩和谐"));
        dims.put("OCCASION", dimension(occasion, wo, "场合契合"));
        result.setDimensionScores(dims);
        result.setTotalScore(totalScore);

        if (requirements != null) {
            applyRequirements(result, requirements, styleName);
            int adjusted = clamp((int) Math.round(
                    ((Integer) ((Map<?, ?>) result.getDimensionScores().get("STYLE")).get("score") * ws
                            + (Integer) ((Map<?, ?>) result.getDimensionScores().get("COLOR")).get("score") * wc
                            + (Integer) ((Map<?, ?>) result.getDimensionScores().get("OCCASION")).get("score") * wo)
                            / (double) total));
            result.setTotalScore(adjusted);
        }
        if (result.getSuggestions().isEmpty()) {
            result.getSuggestions().add("三个维度表现稳定，保持当前搭配逻辑");
        }
        return result;
    }

    /** 从 wardrobe_outfit 的固定槽位 + 首饰 JSON 拼出衣物 ID 列表 */
    public List<Long> outfitItemIds(String accessoryJson, Long... fixedIds) {
        List<Long> ids = new ArrayList<>();
        for (Long id : fixedIds) {
            if (id != null) ids.add(id);
        }
        if (accessoryJson != null && !accessoryJson.isBlank()) {
            try {
                List<Long> accessories = objectMapper.readValue(accessoryJson, new TypeReference<>() {
                });
                ids.addAll(accessories);
            } catch (Exception ignored) {
                // 存量脏 JSON 不阻塞打分，按固定槽位计分
            }
        }
        return ids;
    }

    /* ---------------- 维度计算 ---------------- */

    private int styleScore(List<WardrobeItem> items, Map<String, Integer> styleCount,
                           Map<String, String> styleName, List<String> reasons) {
        int score = styleCount.isEmpty() ? 72 : 95 - (styleCount.size() - 1) * 12;
        if (styleCount.size() > 1) {
            List<String> names = new ArrayList<>(styleCount.keySet()).stream()
                    .limit(3).map(c -> styleName.getOrDefault(c, c)).toList();
            reasons.add("风格标签分散：" + String.join("×", names));
        }
        boolean hasTop = items.stream().anyMatch(i -> "TOP".equals(i.getCategory()) || "DRESS".equals(i.getCategory()));
        boolean hasBottom = items.stream().anyMatch(i -> "BOTTOM".equals(i.getCategory()) || "DRESS".equals(i.getCategory()));
        if (!hasTop || !hasBottom) {
            reasons.add("搭配缺" + (!hasBottom ? "下装" : "上装") + "，风格不完整");
            score -= 8;
        }
        if (items.size() < 2) {
            reasons.add("单件搭配缺少层次");
            score -= 10;
        }
        return clamp(score);
    }

    private int colorScore(List<WardrobeItem> items, List<String> reasons) {
        List<String> colors = items.stream().map(WardrobeItem::getColorCode)
                .filter(c -> c != null && !c.isBlank()).toList();
        if (colors.size() < items.size()) {
            reasons.add("有单品未填主色，色彩分按保守值计");
        }
        if (colors.isEmpty()) return 50;
        if (colors.size() == 1) return 78;
        int sum = 0;
        int pairs = 0;
        for (int i = 0; i < colors.size(); i++) {
            for (int j = i + 1; j < colors.size(); j++) {
                int s = stylistService.colorHarmony(colors.get(i), colors.get(j));
                sum += s;
                pairs++;
                if (s < 60) {
                    reasons.add("配色冲突：" + WardrobeService.colorName(colors.get(i))
                            + "×" + WardrobeService.colorName(colors.get(j)));
                }
            }
        }
        return clamp((int) Math.round(sum / (double) pairs));
    }

    private int occasionScore(List<WardrobeItem> items, List<String> reasons) {
        Map<String, Integer> occasions = countField(items, WardrobeItem::getOccasion);
        String main = dominant(occasions);
        double share = main == null ? 0 : occasions.get(main) / (double) items.size();
        int score = (int) Math.round(58 + 38 * share);
        if (occasions.size() > 1) {
            reasons.add("场合混搭：" + String.join("×", new ArrayList<>(occasions.keySet()).stream().limit(3).toList()));
        }
        int seasonSum = 0;
        for (WardrobeItem item : items) {
            int bonus = stylistService.seasonFit(item.getSeason());
            seasonSum += bonus;
            if (bonus == 0 && item.getSeason() != null && !"ALL".equals(item.getSeason())) {
                reasons.add("季节不适配：" + item.getSeason() + "×当前" + stylistService.seasonCode());
                break;
            }
        }
        return clamp(score + seasonSum / items.size());
    }

    /* ---------------- 挑战主题要求 ---------------- */

    @SuppressWarnings("unchecked")
    private void applyRequirements(ScoreResult result, Map<String, Object> req, Map<String, String> styleName) {
        Map<String, Object> check = new LinkedHashMap<>();
        Object styleReq = req.get("requiredStyle");
        if (styleReq != null && !String.valueOf(styleReq).isBlank()) {
            String want = String.valueOf(styleReq);
            boolean ok = want.equals(result.getDominantStyle());
            bump(result, "STYLE", ok ? 10 : -10);
            check.put("requiredStyle", want);
            check.put("styleMatched", ok);
            if (!ok) result.getSuggestions().add("风格不符合主题：" + styleName.getOrDefault(want, want));
        }
        Object occasionReq = req.get("requiredOccasion");
        if (occasionReq != null && !String.valueOf(occasionReq).isBlank()) {
            String want = String.valueOf(occasionReq);
            boolean ok = want.equals(result.getDominantOccasion());
            bump(result, "OCCASION", ok ? 10 : -10);
            check.put("requiredOccasion", want);
            check.put("occasionMatched", ok);
            if (!ok) result.getSuggestions().add("场合不符合主题：" + want);
        }
        Object colorsReq = req.get("requiredColors");
        if (colorsReq instanceof List<?> list && !list.isEmpty()) {
            boolean ok = list.stream().anyMatch(want -> result.getColors().stream()
                    .anyMatch(c -> c.equalsIgnoreCase(String.valueOf(want))));
            bump(result, "COLOR", ok ? 8 : -8);
            check.put("requiredColors", list);
            check.put("colorsMatched", ok);
            if (!ok) result.getSuggestions().add("主色不符合主题要求：" + list);
        }
        result.getExtras().put("requirementCheck", check);
    }

    private void bump(ScoreResult result, String key, int delta) {
        Map<String, Object> dim = (Map<String, Object>) result.getDimensionScores().get(key);
        dim.put("score", clamp((Integer) dim.get("score") + delta));
    }

    /* ---------------- 工具 ---------------- */

    private Map<String, Object> dimension(int score, int weight, String label) {
        Map<String, Object> dim = new LinkedHashMap<>();
        dim.put("label", label);
        dim.put("score", score);
        dim.put("weight", weight);
        return dim;
    }

    private int weight(Map<String, Object> weights, String key, int fallback) {
        if (weights == null || weights.get(key) == null) return fallback;
        return ((Number) weights.get(key)).intValue();
    }

    private <T> Map<String, Integer> countField(List<T> rows, java.util.function.Function<T, String> getter) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (T row : rows) {
            String value = getter.apply(row);
            if (value == null || value.isBlank()) continue;
            counts.merge(value, 1, Integer::sum);
        }
        return counts;
    }

    private String dominant(Map<String, Integer> counts) {
        return counts.entrySet().stream()
                .sorted((a, b) -> {
                    int c = Integer.compare(b.getValue(), a.getValue());
                    return c != 0 ? c : a.getKey().compareTo(b.getKey());
                })
                .map(Map.Entry::getKey).findFirst().orElse(null);
    }

    private int clamp(int v) {
        return Math.max(0, Math.min(100, v));
    }
}

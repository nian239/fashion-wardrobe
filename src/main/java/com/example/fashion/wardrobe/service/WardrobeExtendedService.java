package com.example.fashion.wardrobe.service;

import com.example.fashion.common.BizException;
import com.example.fashion.common.UserContext;
import com.example.fashion.wardrobe.domain.WardrobeItem;
import com.example.fashion.wardrobe.domain.WardrobeOutfit;
import com.example.fashion.wardrobe.repository.OutfitFeedbackMapper;
import com.example.fashion.wardrobe.repository.StylePreferenceMapper;
import com.example.fashion.wardrobe.repository.WardrobeItemMapper;
import com.example.fashion.wardrobe.repository.WardrobeOutfitMapper;
import com.example.fashion.wardrobe.repository.WardrobePrefMapper;
import com.example.fashion.wardrobe.repository.WearRecordMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/** 设计06：反馈闭环 / 穿着记录 / 风格 DNA / 洞察 / 今天穿什么 / 缺件提示开关 */
@Service
public class WardrobeExtendedService {

    private final WardrobeItemMapper itemMapper;
    private final WardrobeOutfitMapper outfitMapper;
    private final WardrobePrefMapper prefMapper;
    private final WearRecordMapper wearMapper;
    private final OutfitFeedbackMapper feedbackMapper;
    private final StylePreferenceMapper preferenceMapper;
    private final StylePreferenceService preferenceService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public WardrobeExtendedService(WardrobeItemMapper itemMapper, WardrobeOutfitMapper outfitMapper,
                                   WardrobePrefMapper prefMapper, WearRecordMapper wearMapper,
                                   OutfitFeedbackMapper feedbackMapper, StylePreferenceMapper preferenceMapper,
                                   StylePreferenceService preferenceService) {
        this.itemMapper = itemMapper;
        this.outfitMapper = outfitMapper;
        this.prefMapper = prefMapper;
        this.wearMapper = wearMapper;
        this.feedbackMapper = feedbackMapper;
        this.preferenceMapper = preferenceMapper;
        this.preferenceService = preferenceService;
    }

    /* ---------------- P2-3 反馈闭环 ---------------- */

    @Transactional
    public Map<String, Object> feedback(Long outfitId, String feedback) {
        if (!"LIKE".equals(feedback) && !"DISLIKE".equals(feedback)) {
            throw new BizException("反馈只能是 LIKE 或 DISLIKE");
        }
        Long userId = UserContext.userId();
        WardrobeOutfit outfit = outfitMapper.findById(outfitId);
        if (outfit == null) throw BizException.notFound("搭配不存在");
        if (!UserContext.OWNER_USER.equals(outfit.getOwnerType())
                || !String.valueOf(userId).equals(outfit.getOwnerId())) {
            throw BizException.forbidden("无权反馈他人的搭配");
        }
        String old = feedbackMapper.find(userId, outfitId);
        if (old != null && old.equals(feedback)) {
            feedbackMapper.delete(userId, outfitId);
            applyWeights(outfit, old, null);
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("feedback", null);
            data.put("canceled", true);
            return data;
        }
        if (old == null) feedbackMapper.insert(userId, outfitId, feedback);
        else feedbackMapper.update(userId, outfitId, feedback);
        applyWeights(outfit, old, feedback);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("feedback", feedback);
        data.put("canceled", false);
        return data;
    }

    private void applyWeights(WardrobeOutfit outfit, String oldFeedback, String newFeedback) {
        List<Long> ids = new ArrayList<>();
        addIfPresent(ids, outfit.getTopItemId());
        addIfPresent(ids, outfit.getBottomItemId());
        addIfPresent(ids, outfit.getShoesItemId());
        addIfPresent(ids, outfit.getBagItemId());
        ids.addAll(readIds(outfit.getAccessoryItemIds()));
        if (ids.isEmpty()) return;
        List<String> colors = new ArrayList<>();
        List<String> categories = new ArrayList<>();
        for (WardrobeItem item : itemMapper.listByIds(ids)) {
            colors.add(item.getColorCode());
            categories.add(item.getCategory());
        }
        preferenceService.applyFeedback(oldFeedback, newFeedback, colors, categories);
    }

    private static void addIfPresent(List<Long> ids, Long id) {
        if (id != null) ids.add(id);
    }

    private List<Long> readIds(String json) {
        if (json == null || json.isBlank()) return List.of();
        try { return objectMapper.readValue(json, new TypeReference<List<Long>>() {}); }
        catch (Exception e) { return List.of(); }
    }

    @Transactional
    public Map<String, Object> wear(Long outfitId, Long itemId) {
        if (outfitId == null && itemId == null) throw new BizException("请选择搭配或单品");
        Long userId = UserContext.userId();
        int count = 0;
        if (outfitId != null) {
            WardrobeOutfit outfit = outfitMapper.findById(outfitId);
            if (outfit == null) throw BizException.notFound("搭配不存在");
            if (!String.valueOf(userId).equals(outfit.getOwnerId())) throw BizException.forbidden("无权操作该搭配");
            count += wearMapper.insert(userId, outfitId, null);
            List<Long> ids = new ArrayList<>();
            addIfPresent(ids, outfit.getTopItemId());
            addIfPresent(ids, outfit.getBottomItemId());
            addIfPresent(ids, outfit.getShoesItemId());
            addIfPresent(ids, outfit.getBagItemId());
            for (Long id : ids) count += itemMapper.incrementWearCount(id);
        } else {
            WardrobeItem item = itemMapper.findById(itemId);
            if (item == null) throw BizException.notFound("衣物不存在");
            if (!UserContext.OWNER_USER.equals(item.getOwnerType())
                    || !String.valueOf(userId).equals(item.getOwnerId())) throw BizException.forbidden("无权操作该衣物");
            count += wearMapper.insert(userId, null, itemId);
            count += itemMapper.incrementWearCount(itemId);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("recorded", count);
        return data;
    }

    public Map<String, Object> styleDna() {
        Map<String, Integer> scores = preferenceMapper.findByUser(UserContext.userId()).stream()
                .collect(Collectors.toMap(r -> String.valueOf(r.get("colorCode")) + "|" + String.valueOf(r.get("category")),
                        r -> ((Number) r.get("score")).intValue()));
        List<Map<String, Object>> top = scores.entrySet().stream()
                .sorted(Comparator.<Map.Entry<String, Integer>>comparingInt(Map.Entry::getValue).reversed())
                .limit(5).map(e -> {
                    String[] parts = e.getKey().split("\\|", 2);
                    Map<String, Object> view = new LinkedHashMap<>();
                    view.put("colorCode", parts[0]);
                    view.put("category", parts.length > 1 ? parts[1] : "");
                    view.put("score", e.getValue());
                    return view;
                }).toList();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("preferences", top);
        data.put("scoreMap", preferenceService.scoreMap());
        return data;
    }

    /* ---------------- P2-4 衣橱洞察 ---------------- */

    public Map<String, Object> insights() {
        String owner = UserContext.requireOwnerId();
        List<WardrobeItem> items = itemMapper.listByOwner(UserContext.OWNER_USER, owner,
                null, null, null, WardrobeItem.STATUS_ACTIVE);
        BigDecimal totalValue = BigDecimal.ZERO;
        List<Map<String, Object>> idle = new ArrayList<>();
        Map<String, Integer> colorCount = new LinkedHashMap<>();
        List<Map<String, Object>> costRows = new ArrayList<>();
        for (WardrobeItem item : items) {
            colorCount.merge(item.getColorCode(), 1, Integer::sum);
            if (item.getPurchasePrice() != null) {
                totalValue = totalValue.add(item.getPurchasePrice());
                int wears = item.getWearCount() == null ? 0 : item.getWearCount();
                BigDecimal cost = item.getPurchasePrice().divide(BigDecimal.valueOf(Math.max(wears, 1)), 2,
                        java.math.RoundingMode.HALF_UP);
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("itemId", item.getId());
                row.put("name", item.getName());
                row.put("purchasePrice", item.getPurchasePrice());
                row.put("wearCount", wears);
                row.put("costPerWear", cost);
                costRows.add(row);
            }
            boolean oldEnough = item.getPurchaseDate() != null
                    && item.getPurchaseDate().isBefore(LocalDate.now().minusDays(90));
            if (oldEnough && (item.getWearCount() == null || item.getWearCount() == 0)) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("itemId", item.getId());
                row.put("name", item.getName());
                row.put("purchaseDate", item.getPurchaseDate());
                idle.add(row);
            }
        }
        Comparator<Map<String, Object>> byCost = Comparator.comparing((Map<String, Object> m) ->
                (BigDecimal) m.get("costPerWear")).reversed();
        costRows.sort(byCost);
        List<Map<String, Object>> topColors = new ArrayList<>();
        colorCount.entrySet().stream()
                .sorted(Comparator.<Map.Entry<String, Integer>>comparingInt(Map.Entry::getValue).reversed())
                .limit(3).forEach(e -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("colorCode", e.getKey());
                    row.put("count", e.getValue());
                    topColors.add(row);
                });

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("totalValue", totalValue);
        data.put("idleItems", idle);
        data.put("topColors", topColors);
        data.put("costPerWear", Map.of("highest", costRows.stream().limit(5).toList(),
                "lowest", costRows.stream().skip(Math.max(0, costRows.size() - 5)).toList()));
        data.put("pricedCount", costRows.size());
        return data;
    }

    /* ---------------- P2-2 今天穿什么 ---------------- */

    public Map<String, Object> outfitOfDay(String occasion, String season, String thickness,
                                           int avoidRecent, int seed) {
        String owner = UserContext.requireOwnerId();
        Set<Long> recent = Set.copyOf(wearMapper.recentItemIds(UserContext.userId(), Math.max(0, avoidRecent)));
        Map<String, Object> picked = new LinkedHashMap<>();
        List<Map<String, Object>> reasons = new ArrayList<>();
        for (String cat : List.of("TOP", "BOTTOM", "DRESS", "SHOES", "BAG", "ACCESSORY")) {
            List<WardrobeItem> candidates = itemMapper.listByOwner(UserContext.OWNER_USER, owner,
                    cat, blank(season), blank(occasion), WardrobeItem.STATUS_ACTIVE).stream()
                    .filter(i -> thickness == null || thickness.isBlank()
                            || i.getThickness() == null || thickness.equalsIgnoreCase(i.getThickness()))
                    .filter(i -> !recent.contains(i.getId()))
                    .sorted(Comparator.comparingInt((WardrobeItem i) ->
                            preferenceService.bonus(i.getColorCode(), i.getCategory())).reversed()
                            .thenComparing(WardrobeItem::getId))
                    .toList();
            if (candidates.isEmpty()) continue;
            // 连衣裙占上装区：已有上装时不再单独选连衣裙，反之亦然
            if ("DRESS".equals(cat) && picked.containsKey("top")) continue;
            if ("TOP".equals(cat) && picked.containsKey("dress")) continue;
            WardrobeItem item = candidates.get(Math.abs(seed) % candidates.size());
            String zone = "DRESS".equals(cat) ? "dress" : cat.toLowerCase();
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("itemId", item.getId());
            view.put("name", item.getName());
            view.put("category", item.getCategory());
            view.put("colorCode", item.getColorCode());
            view.put("imageUrl", item.getImageUrl());
            view.put("reason", "适合" + (occasion == null ? "日常" : occasion)
                    + "，" + WardrobeService.colorName(item.getColorCode()) + "好搭");
            picked.put(zone, view);
            reasons.add(view);
        }
        if (picked.isEmpty()) throw BizException.notFound("没有符合条件的衣物，换个筛选试试");
        Map<String, Object> data = new LinkedHashMap<>(picked);
        data.put("items", reasons);
        data.put("occasion", blank(occasion));
        data.put("season", blank(season));
        data.put("thickness", blank(thickness));
        return data;
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    /* ---------------- 缺件提示开关 ---------------- */

    public Map<String, Object> fillHint(Boolean enabled) {
        Long userId = UserContext.userId();
        if (enabled != null) {
            int value = enabled ? 1 : 0;
            if (prefMapper.findEnabled(userId) == null) prefMapper.insert(userId, value);
            else prefMapper.update(userId, value);
        }
        Integer current = prefMapper.findEnabled(userId);
        return Map.of("fillHintEnabled", current == null || current == 1);
    }
}

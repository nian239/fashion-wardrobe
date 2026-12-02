package com.example.fashion.play.service;

import com.example.fashion.common.BizException;
import com.example.fashion.play.domain.OutfitScore;
import com.example.fashion.play.domain.RankedOutfitRow;
import com.example.fashion.play.domain.ScoreResult;
import com.example.fashion.play.repository.OutfitScoreMapper;
import com.example.fashion.play.repository.PlayLookupMapper;
import com.example.fashion.wardrobe.domain.WardrobeItem;
import com.example.fashion.wardrobe.domain.WardrobeOutfit;
import com.example.fashion.wardrobe.repository.WardrobeItemMapper;
import com.example.fashion.wardrobe.repository.WardrobeOutfitMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 搭配打分与客观分榜单：分数唯一来源是规则引擎，社区数据不参与 */
@Service
public class ScoreService {

    private final WardrobeOutfitMapper outfitMapper;
    private final WardrobeItemMapper itemMapper;
    private final OutfitScoreMapper scoreMapper;
    private final PlayLookupMapper lookupMapper;
    private final ScoreEngine engine;
    private final BadgeService badgeService;
    private final ObjectMapper objectMapper;

    public ScoreService(WardrobeOutfitMapper outfitMapper, WardrobeItemMapper itemMapper,
                        OutfitScoreMapper scoreMapper, PlayLookupMapper lookupMapper,
                        ScoreEngine engine, BadgeService badgeService, ObjectMapper objectMapper) {
        this.outfitMapper = outfitMapper;
        this.itemMapper = itemMapper;
        this.scoreMapper = scoreMapper;
        this.lookupMapper = lookupMapper;
        this.engine = engine;
        this.badgeService = badgeService;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public Map<String, Object> scoreOutfit(Long userId, Long outfitId) {
        WardrobeOutfit outfit = outfitMapper.findById(outfitId);
        if (outfit == null) {
            throw BizException.notFound("搭配不存在");
        }
        if (!com.example.fashion.common.UserContext.OWNER_USER.equals(outfit.getOwnerType())
                || !String.valueOf(userId).equals(outfit.getOwnerId())) {
            throw BizException.forbidden("只能给自己的搭配打分");
        }
        List<Long> ids = engine.outfitItemIds(outfit.getAccessoryItemIds(), outfit.getTopItemId(),
                outfit.getBottomItemId(), outfit.getDressItemId(), outfit.getShoesItemId(), outfit.getBagItemId());
        ScoreResult result = engine.score(ids, null);

        OutfitScore score = new OutfitScore();
        score.setOutfitId(outfitId);
        score.setUserId(userId);
        score.setTotalScore(result.getTotalScore());
        score.setDimensionScores(write(result.getDimensionScores()));
        score.setSuggestions(write(result.getSuggestions()));
        scoreMapper.upsert(score);

        OutfitScore saved = scoreMapper.findByOutfitId(outfitId);
        int rank = scoreMapper.rankOf(saved.getId());
        boolean badgeGranted = false;
        if (rank <= 10) {
            badgeGranted = badgeService.grant(userId, "RANKING_TOP10", "RANKING", saved.getId());
        }
        Map<String, Object> view = scoreView(saved, outfit, null, userId);
        view.put("rank", rank);
        view.put("badgeGranted", badgeGranted);
        view.put("suggestionList", result.getSuggestions());
        return view;
    }

    /** 榜单：period=all|weekly，zoneId 按分区映射标签聚合；点赞数据完全不参与 */
    public List<Map<String, Object>> ranking(Long zoneId, String period, Long viewerId) {
        Set<Long> zoneProducts = zoneId == null ? null : new HashSet<>(lookupMapper.findProductIdsByZone(zoneId));
        List<RankedOutfitRow> rows = scoreMapper.rankAll(period);
        // 批量装配搭配与单品，避免循环内逐条查库（N+1）
        Map<Long, Set<Long>> productIdsByOutfit = loadProductIdsByOutfit(rows);
        List<Map<String, Object>> out = new ArrayList<>();
        for (RankedOutfitRow row : rows) {
            if (zoneProducts != null && !matchesZone(productIdsByOutfit.get(row.getOutfitId()), zoneProducts)) {
                continue;
            }
            out.add(scoreView(null, null, row, viewerId));
            if (out.size() >= 50) break;
        }
        return out;
    }

    /** 商品详情只读展示：包含该商品的上榜搭配 Top 3 */
    public List<Map<String, Object>> rankedOutfits(Long productId, Long viewerId) {
        List<RankedOutfitRow> rows = scoreMapper.rankAll("all");
        Map<Long, Set<Long>> productIdsByOutfit = loadProductIdsByOutfit(rows);
        List<Map<String, Object>> out = new ArrayList<>();
        int scanned = 0;
        for (RankedOutfitRow row : rows) {
            if (scanned++ >= 50) break;   // 与榜单展示上限保持一致
            Set<Long> productIds = productIdsByOutfit.get(row.getOutfitId());
            if (productIds != null && productIds.contains(productId)) {
                out.add(scoreView(null, null, row, viewerId));
                if (out.size() >= 3) break;
            }
        }
        return out;
    }

    /** 榜单 LOOK 公开预览：仅限已上榜（有客观分）的搭配，展示拆解单品供跳转商品详情 */
    public Map<String, Object> rankedOutfitPreview(Long outfitId) {
        OutfitScore score = scoreMapper.findByOutfitId(outfitId);
        WardrobeOutfit outfit = outfitMapper.findById(outfitId);
        if (score == null || outfit == null) {
            throw BizException.notFound("该搭配不在榜单中");
        }
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("outfitId", outfitId);
        view.put("outfitName", outfit.getOutfitName());
        view.put("previewUrl", outfit.getPreviewUrl());
        view.put("totalScore", score.getTotalScore());
        view.put("dimensionScores", parseObject(score.getDimensionScores()));
        view.put("author", maskUser(score.getUserId()));
        List<Map<String, Object>> items = new ArrayList<>();
        List<Long> ids = engine.outfitItemIds(outfit.getAccessoryItemIds(), outfit.getTopItemId(),
                outfit.getBottomItemId(), outfit.getDressItemId(), outfit.getShoesItemId(), outfit.getBagItemId());
        if (!ids.isEmpty()) {
            for (WardrobeItem item : itemMapper.listByIds(ids)) {
                if (item.getProductId() == null) continue;
                Map<String, Object> it = new LinkedHashMap<>();
                it.put("productId", item.getProductId());
                it.put("name", item.getName());
                it.put("imageUrl", item.getImageUrl());
                items.add(it);
            }
        }
        view.put("items", items);
        return view;
    }

    /* ---------------- 内部工具 ---------------- */

    private boolean matchesZone(Set<Long> productIds, Set<Long> zoneProducts) {
        if (productIds == null) {
            return false;
        }
        return productIds.stream().anyMatch(zoneProducts::contains);
    }

    /**
     * 批量装配：outfitId → 该搭配包含的商品 id 集合。
     * 一次 IN 查询取搭配、一次 IN 查询取衣物，消除榜单装配的 N+1。
     */
    private Map<Long, Set<Long>> loadProductIdsByOutfit(List<RankedOutfitRow> rows) {
        Map<Long, Set<Long>> result = new HashMap<>();
        if (rows == null || rows.isEmpty()) {
            return result;
        }
        List<Long> outfitIds = rows.stream().map(RankedOutfitRow::getOutfitId)
                .filter(java.util.Objects::nonNull).distinct().toList();
        if (outfitIds.isEmpty()) {
            return result;
        }
        List<WardrobeOutfit> outfits = outfitMapper.findByIds(outfitIds);
        Map<Long, List<Long>> itemIdsByOutfit = new HashMap<>();
        List<Long> allItemIds = new ArrayList<>();
        for (WardrobeOutfit outfit : outfits) {
            List<Long> ids = engine.outfitItemIds(outfit.getAccessoryItemIds(), outfit.getTopItemId(),
                    outfit.getBottomItemId(), outfit.getDressItemId(), outfit.getShoesItemId(), outfit.getBagItemId());
            itemIdsByOutfit.put(outfit.getId(), ids);
            allItemIds.addAll(ids);
        }
        Map<Long, Long> itemProduct = new HashMap<>();
        if (!allItemIds.isEmpty()) {
            for (WardrobeItem item : itemMapper.listByIds(allItemIds)) {
                if (item.getProductId() != null) {
                    itemProduct.put(item.getId(), item.getProductId());
                }
            }
        }
        for (Map.Entry<Long, List<Long>> entry : itemIdsByOutfit.entrySet()) {
            Set<Long> productIds = new HashSet<>();
            for (Long itemId : entry.getValue()) {
                Long pid = itemProduct.get(itemId);
                if (pid != null) {
                    productIds.add(pid);
                }
            }
            result.put(entry.getKey(), productIds);
        }
        return result;
    }

    private Set<Long> productIdsOf(WardrobeOutfit outfit) {
        List<Long> ids = engine.outfitItemIds(outfit.getAccessoryItemIds(), outfit.getTopItemId(),
                outfit.getBottomItemId(), outfit.getDressItemId(), outfit.getShoesItemId(), outfit.getBagItemId());
        Set<Long> productIds = new HashSet<>();
        if (!ids.isEmpty()) {
            for (WardrobeItem item : itemMapper.listByIds(ids)) {
                if (item.getProductId() != null) productIds.add(item.getProductId());
            }
        }
        return productIds;
    }

    private Map<String, Object> scoreView(OutfitScore score, WardrobeOutfit outfit,
                                          RankedOutfitRow row, Long viewerId) {
        Map<String, Object> view = new LinkedHashMap<>();
        if (row == null) {
            view.put("scoreId", score.getId());
            view.put("outfitId", score.getOutfitId());
            view.put("userId", score.getUserId());
            view.put("totalScore", score.getTotalScore());
            view.put("outfitName", outfit.getOutfitName());
            view.put("previewUrl", outfit.getPreviewUrl());
            view.put("scoredAt", score.getScoredAt());
            view.put("dimensionScores", parseObject(score.getDimensionScores()));
            view.put("author", maskUser(score.getUserId()));
            view.put("mine", viewerId != null && viewerId.equals(score.getUserId()));
        } else {
            view.put("scoreId", row.getScoreId());
            view.put("outfitId", row.getOutfitId());
            view.put("userId", row.getUserId());
            view.put("totalScore", row.getTotalScore());
            view.put("outfitName", row.getOutfitName());
            view.put("previewUrl", row.getPreviewUrl());
            view.put("scoredAt", row.getScoredAt());
            view.put("dimensionScores", parseObject(row.getDimensionScores()));
            view.put("suggestions", parseList(row.getSuggestions()));
            view.put("author", mask(row.getNickname(), row.getUsername()));
            view.put("mine", viewerId != null && viewerId.equals(row.getUserId()));
        }
        return view;
    }

    private String maskUser(Long userId) {
        return "U" + userId + "***";
    }

    private String mask(String nickname, String username) {
        String name = nickname == null || nickname.isBlank() ? username : nickname;
        if (name == null || name.isBlank()) return "***";
        return name.charAt(0) + "*";
    }

    private String write(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            throw new IllegalStateException("JSON 序列化失败", ex);
        }
    }

    private Map<String, Object> parseObject(String json) {
        try {
            return json == null ? new LinkedHashMap<>() : objectMapper.readValue(json, new TypeReference<>() {
            });
        } catch (Exception ex) {
            return new LinkedHashMap<>();
        }
    }

    private List<String> parseList(String json) {
        try {
            return json == null ? List.of() : objectMapper.readValue(json, new TypeReference<>() {
            });
        } catch (Exception ex) {
            return List.of();
        }
    }
}

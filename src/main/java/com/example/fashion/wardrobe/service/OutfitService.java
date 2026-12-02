package com.example.fashion.wardrobe.service;

import com.example.fashion.common.BizException;
import com.example.fashion.common.UserContext;
import com.example.fashion.play.service.BadgeService;
import com.example.fashion.product.domain.Category;
import com.example.fashion.wardrobe.domain.WardrobeItem;
import com.example.fashion.wardrobe.domain.WardrobeOutfit;
import com.example.fashion.wardrobe.repository.WardrobeItemMapper;
import com.example.fashion.wardrobe.repository.WardrobeOutfitMapper;
import com.example.fashion.wardrobe.repository.WardrobePrefMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 我的搭配：四区（上装 / 下装 / 鞋包 / 外层配饰）引用自有衣物。
 * <p>
 * 与旧实现的差别：不再要求衣物属于某个"房间"，改为校验
 * "衣物属于当前 USER 且 status=ACTIVE"；roomId 退化为可选的场景标签。
 */
@Service
public class OutfitService {

    /** 上装区可放的品类：普通上装，或可整套成立的连衣裙（TR-2：判定走 Category 枚举） */
    private static final List<String> TOP_ZONE_CATEGORIES = List.of(
            Category.TOP.getCode(), Category.DRESS.getCode());

    private final WardrobeOutfitMapper outfitMapper;
    private final WardrobeItemMapper itemMapper;
    private final WardrobeService wardrobeService;
    private final FillService fillService;
    private final WardrobePrefMapper prefMapper;
    private final BadgeService badgeService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public OutfitService(WardrobeOutfitMapper outfitMapper, WardrobeItemMapper itemMapper,
                         WardrobeService wardrobeService, FillService fillService,
                         WardrobePrefMapper prefMapper, BadgeService badgeService) {
        this.outfitMapper = outfitMapper;
        this.itemMapper = itemMapper;
        this.wardrobeService = wardrobeService;
        this.fillService = fillService;
        this.prefMapper = prefMapper;
        this.badgeService = badgeService;
    }

    /**
     * 保存一套搭配。roomId 可空（仅作场景标签）；四区至少要有上装或下装之一。
     * <p>
     * 连衣裙（DRESS）参与搭配：可以放进上装区，此时整套由裙装承担，下装区必须为空。
     */
    @Transactional
    public Map<String, Object> save(Long topItemId, Long bottomItemId, Long bagItemId,
                                    Long dressItemId, Long shoesItemId,
                                    List<Long> accessoryItemIds, String outfitName, String previewUrl,
                                    Long roomId) {
        if (topItemId == null && bottomItemId == null && dressItemId == null) {
            throw new BizException("一套搭配至少需要一件上装或下装");
        }
        if (roomId != null) {
            wardrobeService.requireRoom(roomId);
        }
        // 连衣裙占上装区（DDL 冗余镜像），未指定 top 时自动落到上装区
        if (topItemId == null && dressItemId != null) topItemId = dressItemId;
        if (dressItemId != null && !dressItemId.equals(topItemId)) {
            throw new BizException("连衣裙只能放在上装区");
        }
        WardrobeItem top = validateTop(topItemId);
        if (dressItemId != null && (top == null || !WardrobeItem.CATEGORY_DRESS.equals(top.getCategory()))) {
            throw new BizException("连衣裙字段与衣物品类不一致");
        }
        validateItem(bottomItemId, "BOTTOM");
        if (top != null && WardrobeItem.CATEGORY_DRESS.equals(top.getCategory()) && bottomItemId != null) {
            throw new BizException("连衣裙无需再选下装");
        }
        validateItem(shoesItemId, "SHOES");
        validateItem(bagItemId, "BAG");
        if (accessoryItemIds != null) {
            for (Long id : accessoryItemIds) {
                validateItem(id, "ACCESSORY");
            }
        }

        WardrobeOutfit outfit = new WardrobeOutfit();
        outfit.setOwnerType(UserContext.OWNER_USER);
        outfit.setOwnerId(UserContext.requireOwnerId());
        outfit.setRoomId(roomId);
        outfit.setTopItemId(topItemId);
        outfit.setBottomItemId(bottomItemId);
        outfit.setDressItemId(top != null && WardrobeItem.CATEGORY_DRESS.equals(top.getCategory()) ? topItemId : null);
        outfit.setShoesItemId(shoesItemId);
        outfit.setBagItemId(bagItemId);
        outfit.setAccessoryItemIds(writeJson(accessoryItemIds));
        outfit.setOutfitName(outfitName == null || outfitName.isBlank() ? defaultName() : outfitName.trim());
        outfit.setPreviewUrl(previewUrl);
        outfitMapper.insert(outfit);
        badgeService.evaluateWardrobe(UserContext.userId());
        return view(outfit, true);
    }

    /** 我的全部搭配（不按 roomId 过滤） */
    public List<Map<String, Object>> list() {
        List<WardrobeOutfit> outfits = outfitMapper.listByOwner(UserContext.OWNER_USER, UserContext.requireOwnerId());
        List<Map<String, Object>> list = new ArrayList<>();
        for (WardrobeOutfit outfit : outfits) {
            list.add(view(outfit, true));
        }
        return list;
    }

    @Transactional
    public void delete(Long outfitId) {
        WardrobeOutfit outfit = outfitMapper.findById(outfitId);
        if (outfit == null) {
            throw BizException.notFound("搭配不存在");
        }
        if (!UserContext.OWNER_USER.equals(outfit.getOwnerType()) || !UserContext.requireOwnerId().equals(outfit.getOwnerId())) {
            throw BizException.forbidden("无权删除该搭配");
        }
        outfitMapper.deleteOwned(outfitId, UserContext.OWNER_USER, UserContext.requireOwnerId());
    }

    /* ---------------- 内部工具 ---------------- */

    /**
     * 上装区校验：允许 TOP 或 DRESS（连衣裙整体承担"上半身 + 下半身"），返回解析到的衣物。
     * 传 null 表示该区留空，直接返回 null。
     */
    private WardrobeItem validateTop(Long itemId) {
        WardrobeItem item = validateItem(itemId, null);
        if (item == null) {
            return null;
        }
        if (!TOP_ZONE_CATEGORIES.contains(item.getCategory())) {
            throw new BizException("上装区只能放上装或连衣裙，实际为 " + item.getCategory());
        }
        return item;
    }

    /** 校验衣物可用：存在 + 属于当前用户 + 在穿 + 品类匹配（不再校验房间归属） */
    private WardrobeItem validateItem(Long itemId, String expectedCategory) {
        if (itemId == null) {
            return null;
        }
        WardrobeItem item = itemMapper.findById(itemId);
        if (item == null) {
            throw BizException.notFound("搭配引用的衣物不存在");
        }
        if (!UserContext.OWNER_USER.equals(item.getOwnerType()) || !UserContext.requireOwnerId().equals(item.getOwnerId())) {
            throw BizException.forbidden("无权使用他人的衣物");
        }
        if (!WardrobeItem.STATUS_ACTIVE.equals(item.getStatus())) {
            throw new BizException("衣物「" + item.getName() + "」已淘汰，不能用于搭配");
        }
        if (expectedCategory != null && !expectedCategory.equals(item.getCategory())) {
            throw new BizException("衣物分类应为 " + expectedCategory + "，实际为 " + item.getCategory());
        }
        return item;
    }

    private Map<String, Object> view(WardrobeOutfit outfit, boolean withItems) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", outfit.getId());
        view.put("roomId", outfit.getRoomId());
        view.put("topItemId", outfit.getTopItemId());
        view.put("bottomItemId", outfit.getBottomItemId());
        view.put("dressItemId", outfit.getDressItemId());
        view.put("shoesItemId", outfit.getShoesItemId());
        view.put("bagItemId", outfit.getBagItemId());
        List<Long> accessoryIds = readJson(outfit.getAccessoryItemIds());
        view.put("accessoryItemIds", accessoryIds);
        view.put("outfitName", outfit.getOutfitName());
        view.put("previewUrl", outfit.getPreviewUrl());
        view.put("createdAt", outfit.getCreatedAt());

        if (withItems) {
            List<Long> ids = new ArrayList<>();
            if (outfit.getTopItemId() != null) {
                ids.add(outfit.getTopItemId());
            }
            if (outfit.getBottomItemId() != null) {
                ids.add(outfit.getBottomItemId());
            }
            if (outfit.getShoesItemId() != null) {
                ids.add(outfit.getShoesItemId());
            }
            if (outfit.getBagItemId() != null) {
                ids.add(outfit.getBagItemId());
            }
            ids.addAll(accessoryIds);
            List<WardrobeItem> items = ids.isEmpty() ? List.of() : itemMapper.listByIds(ids);
            Map<Long, WardrobeItem> map = new LinkedHashMap<>();
            items.forEach(i -> map.put(i.getId(), i));
            view.put("top", map.get(outfit.getTopItemId()));
            view.put("bottom", map.get(outfit.getBottomItemId()));
            view.put("shoes", map.get(outfit.getShoesItemId()));
            view.put("bag", map.get(outfit.getBagItemId()));
            view.put("accessories", accessoryIds.stream().map(map::get).filter(java.util.Objects::nonNull).toList());
            // 缺件补齐用：哪些区还空着（连衣裙已承担下装，不再提示补下装）
            WardrobeItem topItem = map.get(outfit.getTopItemId());
            boolean dressOnTop = topItem != null && WardrobeItem.CATEGORY_DRESS.equals(topItem.getCategory());
            List<String> missing = new ArrayList<>();
            if (outfit.getTopItemId() == null) {
                missing.add("TOP");
            }
            if (outfit.getBottomItemId() == null && !dressOnTop) {
                missing.add("BOTTOM");
            }
            if (outfit.getBagItemId() == null) {
                missing.add("BAG");
            }
            if (outfit.getShoesItemId() == null) {
                missing.add("SHOES");
            }
            view.put("missingCategories", missing);
            view.put("isDress", dressOnTop);
            view.put("missingSuggestions", missingSuggestions(outfit, missing, map));
        }
        return view;
    }

    /** 功能③：缺件补齐场景化，复用 FillService，不引入新算法 */
    private List<Map<String, Object>> missingSuggestions(WardrobeOutfit outfit, List<String> missing,
                                                         Map<Long, WardrobeItem> itemMap) {
        List<Map<String, Object>> result = new ArrayList<>();
        if (missing.isEmpty()) return result;
        Integer enabled = prefMapper.findEnabled(UserContext.userId());
        if (enabled != null && enabled == 0) return result;
        WardrobeItem anchorItem = itemMap.get(outfit.getTopItemId());
        if (anchorItem == null) anchorItem = itemMap.get(outfit.getBottomItemId());
        if (anchorItem == null) anchorItem = itemMap.get(outfit.getBagItemId());
        String anchorColor = anchorItem == null ? null : anchorItem.getColorCode();
        for (String cat : missing) {
            try {
                Map<String, Object> fill = fillService.fillCandidates(cat, anchorColor, 3);
                List<Map<String, Object>> candidates = new ArrayList<>();
                for (Object o : (List<?>) fill.getOrDefault("list", List.of())) {
                    Map<String, Object> c = (Map<String, Object>) o;
                    Map<String, Object> view = new LinkedHashMap<>();
                    view.put("productId", c.get("productId"));
                    view.put("name", c.get("name"));
                    view.put("price", c.get("price"));
                    view.put("coverUrl", c.get("coverUrl"));
                    view.put("harmonyScore", c.get("harmonyScore"));
                    candidates.add(view);
                }
                Map<String, Object> suggestion = new LinkedHashMap<>();
                suggestion.put("category", cat);
                suggestion.put("label", switch (cat) {
                    case "TOP" -> "一件上装"; case "BOTTOM" -> "一条下装";
                    case "BAG" -> "一个包"; case "SHOES" -> "一双鞋"; default -> "一件搭配";
                });
                suggestion.put("anchorColor", anchorColor);
                suggestion.put("candidates", candidates);
                result.add(suggestion);
            } catch (Exception ex) {
                // 单个品类推荐失败不影响搭配保存结果
            }
        }
        return result;
    }

    private String defaultName() {
        return "搭配 " + LocalDate.now();
    }

    private String writeJson(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return "[]";
        }
        try {
            return objectMapper.writeValueAsString(ids);
        } catch (Exception ex) {
            return "[]";
        }
    }

    private List<Long> readJson(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<Long>>() {
            });
        } catch (Exception ex) {
            return List.of();
        }
    }
}

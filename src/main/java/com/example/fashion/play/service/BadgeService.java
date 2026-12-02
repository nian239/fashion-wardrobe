package com.example.fashion.play.service;

import com.example.fashion.admin.repository.AppConfigMapper;
import com.example.fashion.common.UserContext;
import com.example.fashion.community.repository.OutfitPostMapper;
import com.example.fashion.notification.domain.NotificationEvent;
import com.example.fashion.notification.service.NotificationService;
import com.example.fashion.play.domain.BadgeDefinition;
import com.example.fashion.play.domain.UserBadge;
import com.example.fashion.product.domain.ProductTagRow;
import com.example.fashion.play.repository.BadgeDefinitionMapper;
import com.example.fashion.play.repository.UserBadgeMapper;
import com.example.fashion.product.repository.TagMapper;
import com.example.fashion.wardrobe.repository.WardrobeItemMapper;
import com.example.fashion.wardrobe.repository.WardrobeOutfitMapper;
import com.example.fashion.wardrobe.repository.WishlistMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 数字收藏徽章：只读既有 wishlist / wardrobe 数据做统计，
 * 在之上叠加图鉴包装层；不新增任何收藏字段或收藏体系。
 */
@Service
public class BadgeService {

    private static final Logger log = LoggerFactory.getLogger(BadgeService.class);

    /** 种草姬是 USER 的内容身份徽章，不是角色；来源固定 COMMUNITY */
    public static final String CREATOR_CODE = "CREATOR";
    public static final String CREATOR_SOURCE = "COMMUNITY";

    private final BadgeDefinitionMapper definitionMapper;
    private final UserBadgeMapper userBadgeMapper;
    private final WishlistMapper wishlistMapper;
    private final WardrobeItemMapper itemMapper;
    private final WardrobeOutfitMapper outfitMapper;
    private final TagMapper tagMapper;
    private final NotificationService notificationService;
    private final AppConfigMapper configMapper;
    private final OutfitPostMapper postMapper;

    public BadgeService(BadgeDefinitionMapper definitionMapper, UserBadgeMapper userBadgeMapper,
                        WishlistMapper wishlistMapper, WardrobeItemMapper itemMapper,
                        WardrobeOutfitMapper outfitMapper, TagMapper tagMapper,
                        NotificationService notificationService, AppConfigMapper configMapper,
                        OutfitPostMapper postMapper) {
        this.definitionMapper = definitionMapper;
        this.userBadgeMapper = userBadgeMapper;
        this.wishlistMapper = wishlistMapper;
        this.itemMapper = itemMapper;
        this.outfitMapper = outfitMapper;
        this.tagMapper = tagMapper;
        this.notificationService = notificationService;
        this.configMapper = configMapper;
        this.postMapper = postMapper;
    }

    @Transactional
    public boolean grant(Long userId, String code, String source, Long bizId) {
        if (userId == null || code == null || code.isBlank()) return false;
        BadgeDefinition def = definitionMapper.findByCode(code);
        if (def == null) {
            log.warn("badge_grant_skipped reason=no_definition code={}", code);
            return false;
        }
        if (userBadgeMapper.countByUserAndCode(userId, code) > 0) return false;
        UserBadge badge = new UserBadge();
        badge.setUserId(userId);
        badge.setBadgeCode(code);
        badge.setSource(source);
        try {
            userBadgeMapper.insert(badge);
        } catch (DuplicateKeyException ex) {
            return false;
        }
        Map<String, String> params = new LinkedHashMap<>();
        params.put("badgeName", def.getName());
        params.put("source", source == null ? "玩法" : source);
        notificationService.notify(userId, NotificationEvent.BADGE_GRANTED, params, bizId);
        log.info("badge_granted userId={} code={} source={}", userId, code, source);
        return true;
    }

    /** 收藏触发：总数里程碑 + 同一风格标签收藏数 */
    @Transactional
    public void evaluateCollection(Long userId) {
        if (userId == null) return;
        Map<String, Object> stats = stats(userId);
        if (((Number) stats.get("wishlistTotal")).intValue() >= 10) {
            grant(userId, "WISHLIST_10", "COLLECTION", null);
        }
        if (((Number) stats.get("styleMax")).intValue() >= 3) {
            grant(userId, "STYLE_COLLECTOR_3", "COLLECTION", null);
        }
    }

    /** 衣橱触发：衣物数里程碑 + 搭配保存数 */
    @Transactional
    public void evaluateWardrobe(Long userId) {
        if (userId == null) return;
        Map<String, Object> stats = stats(userId);
        int items = ((Number) stats.get("itemTotal")).intValue();
        if (items >= 20) grant(userId, "WARDROBE_20", "WARDROBE", null);
        if (items >= 50) grant(userId, "WARDROBE_50", "WARDROBE", null);
        if (((Number) stats.get("outfitTotal")).intValue() >= 5) {
            grant(userId, "OUTFIT_5", "WARDROBE", null);
        }
    }

    /**
     * 种草姬触发：帖子过审 / 获赞变化时幂等补算。
     * 门槛来自 app_config，满足「已过审公开帖数」或「累计获赞」其一即发；仍是 USER，不改权限模型。
     */
    @Transactional
    public void evaluateCreator(Long userId) {
        if (userId == null) return;
        if (userBadgeMapper.countByUserAndCode(userId, CREATOR_CODE) > 0) return;
        int minPosts = configInt("creator_badge_min_posts", 3);
        int minLikes = configInt("creator_badge_min_likes", 20);
        long posts = postMapper.countPublishedApprovedByUser(userId);
        if (posts >= minPosts) {
            grant(userId, CREATOR_CODE, CREATOR_SOURCE, null);
            return;
        }
        long likes = postMapper.sumLikesByUser(userId);
        if (likes >= minLikes) {
            grant(userId, CREATOR_CODE, CREATOR_SOURCE, null);
        }
    }

    /** 内容流作者位展示用：只查既有 user_badge，不新增角色或字段 */
    public boolean hasBadge(Long userId, String code) {
        return userId != null && code != null && userBadgeMapper.countByUserAndCode(userId, code) > 0;
    }

    private int configInt(String key, int fallback) {
        String value = configMapper.findValue(key);
        if (value == null || value.isBlank()) return fallback;
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    /** 我的徽章 + 全量图鉴进度；读时做幂等补算，覆盖历史累计已达标的场景 */
    @Transactional
    public Map<String, Object> mine(Long userId) {
        evaluateCollection(userId);
        evaluateWardrobe(userId);
        evaluateCreator(userId);
        Map<String, Object> stats = stats(userId);
        Map<String, UserBadge> earnedMap = new LinkedHashMap<>();
        for (UserBadge badge : userBadgeMapper.findByUser(userId)) {
            earnedMap.put(badge.getBadgeCode(), badge);
        }

        List<Map<String, Object>> earned = new ArrayList<>();
        List<Map<String, Object>> catalog = new ArrayList<>();
        for (BadgeDefinition def : definitionMapper.findAll()) {
            UserBadge owned = earnedMap.get(def.getCode());
            Map<String, Object> base = new LinkedHashMap<>();
            base.put("code", def.getCode());
            base.put("name", def.getName());
            base.put("description", def.getDescription());
            base.put("iconKey", def.getIconKey());
            base.put("criteriaType", def.getCriteriaType());
            base.put("criteriaValue", def.getCriteriaValue());
            base.put("earned", owned != null);
            if (owned != null) {
                Map<String, Object> row = new LinkedHashMap<>(base);
                row.put("source", owned.getSource());
                row.put("grantedAt", owned.getGrantedAt());
                earned.add(row);
            }
            int[] progress = progress(def, stats, owned != null);
            Map<String, Object> row = new LinkedHashMap<>(base);
            row.put("progress", progress[0]);
            row.put("target", progress[1]);
            catalog.add(row);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("earned", earned);
        result.put("catalog", catalog);
        result.put("stats", stats);
        return result;
    }

    private Map<String, Object> stats(Long userId) {
        String owner = String.valueOf(userId);
        Map<String, Integer> styleCount = new LinkedHashMap<>();
        List<Long> productIds = wishlistMapper.findProductIds(UserContext.OWNER_USER, owner);
        if (!productIds.isEmpty()) {
            for (ProductTagRow row : tagMapper.findByProductIds(productIds)) {
                if ("STYLE".equals(row.getType()) && row.getCode() != null) {
                    styleCount.merge(row.getCode(), 1, Integer::sum);
                }
            }
        }
        int styleMax = styleCount.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("wishlistTotal", productIds.size());
        stats.put("styleMax", styleMax);
        stats.put("itemTotal", itemMapper.countByOwner(UserContext.OWNER_USER, owner));
        stats.put("outfitTotal", outfitMapper.countByOwner(UserContext.OWNER_USER, owner));
        stats.put("creatorPosts", postMapper.countPublishedApprovedByUser(userId));
        stats.put("creatorLikes", postMapper.sumLikesByUser(userId));
        stats.put("creatorMinPosts", configInt("creator_badge_min_posts", 3));
        stats.put("creatorMinLikes", configInt("creator_badge_min_likes", 20));
        return stats;
    }

    private int[] progress(BadgeDefinition def, Map<String, Object> stats, boolean earned) {
        int target = def.getCriteriaValue() == null ? 1 : def.getCriteriaValue();
        String type = def.getCriteriaType();
        int value;
        if ("COLLECTION".equals(type)) {
            value = "STYLE_COLLECTOR_3".equals(def.getCode())
                    ? ((Number) stats.get("styleMax")).intValue()
                    : ((Number) stats.get("wishlistTotal")).intValue();
        } else if ("WARDROBE".equals(type)) {
            value = "OUTFIT_5".equals(def.getCode())
                    ? ((Number) stats.get("outfitTotal")).intValue()
                    : ((Number) stats.get("itemTotal")).intValue();
        } else if ("COMMUNITY".equals(type)) {
            int posts = ((Number) stats.get("creatorPosts")).intValue();
            int likes = ((Number) stats.get("creatorLikes")).intValue();
            int minPosts = ((Number) stats.get("creatorMinPosts")).intValue();
            int minLikes = ((Number) stats.get("creatorMinLikes")).intValue();
            int byPosts = minPosts <= 0 ? 100 : Math.min(100, posts * 100 / minPosts);
            int byLikes = minLikes <= 0 ? 100 : Math.min(100, likes * 100 / minLikes);
            value = earned ? 100 : Math.max(byPosts, byLikes);
            target = 100;
            return new int[]{value, target};
        } else {
            return new int[]{earned ? 1 : 0, 1};
        }
        return new int[]{Math.min(value, target), target};
    }
}

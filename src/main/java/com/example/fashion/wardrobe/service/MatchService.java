package com.example.fashion.wardrobe.service;

import com.example.fashion.admin.repository.ColorHarmonyMapper;
import com.example.fashion.common.UserContext;
import com.example.fashion.product.domain.Category;
import com.example.fashion.wardrobe.domain.WardrobeItem;
import com.example.fashion.wardrobe.repository.WardrobeItemMapper;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 搭配候选：候选源是我自己的衣物（status=ACTIVE），商库不参与搭配。
 * <p>
 * 排序规则：
 * <ol>
 *   <li>以当前上下文锚点衣物（如已选上装）的 color_code 查颜色协调矩阵得协调分（缺省 50）；</li>
 *   <li>叠加当季加权（当季款 +6 / 四季款 +4），总分不超过 100；</li>
 *   <li>游标分页：cursor = base64Base64Url(score:itemId)，保证翻页不重复不跳项。</li>
 * </ol>
 * 颜色直接取 wardrobe_item.color_code，不再 join product——手动录入的衣物同样有色可算。
 */
@Service
public class MatchService {

    private static final int MAX_SCAN = 500;

    private final WardrobeItemMapper itemMapper;
    private final ColorHarmonyMapper colorHarmonyMapper;
    private final StylePreferenceService stylePreferenceService;

    public MatchService(WardrobeItemMapper itemMapper, ColorHarmonyMapper colorHarmonyMapper,
                        StylePreferenceService stylePreferenceService) {
        this.itemMapper = itemMapper;
        this.colorHarmonyMapper = colorHarmonyMapper;
        this.stylePreferenceService = stylePreferenceService;
    }

    /**
     * @param category  目标品类（必填）
     * @param topItemId 上下文锚点衣物ID（可选，一般传已选上装）
     * @param cursor    上一页返回的 nextCursor
     * @param size      每页条数
     */
    public Map<String, Object> candidates(String category, Long topItemId, String cursor, int size) {
        String cat = WardrobeService.requireCategory(category);
        int pageSize = Math.min(Math.max(size, 1), 20);
        String owner = UserContext.requireOwnerId();

        WardrobeItem anchor = resolveAnchor(topItemId, owner);
        String anchorColor = anchor == null ? null : anchor.getColorCode();

        List<WardrobeItem> mine = itemMapper.listForMatch(UserContext.OWNER_USER, owner, cat,
                WardrobeItem.STATUS_ACTIVE, MAX_SCAN);
        String season = currentSeason();

        List<Map<String, Object>> scored = new ArrayList<>();
        for (WardrobeItem item : mine) {
            if (anchor != null && anchor.getId().equals(item.getId())) {
                continue;
            }
            int harmony = anchorColor == null ? 50 : harmony(anchorColor, item.getColorCode());
            int seasonBonus = seasonBonus(item.getSeason(), season);
            int prefBonus = stylePreferenceService.bonus(item.getColorCode(), item.getCategory());
            int total = Math.max(0, Math.min(100, harmony + seasonBonus + prefBonus));

            Map<String, Object> view = new LinkedHashMap<>();
            view.put("itemId", item.getId());
            view.put("name", item.getName());
            view.put("category", item.getCategory());
            view.put("colorCode", item.getColorCode());
            view.put("season", item.getSeason());
            view.put("thickness", item.getThickness());
            view.put("occasion", item.getOccasion());
            view.put("imageUrl", item.getImageUrl());
            view.put("price", null);
            view.put("harmonyScore", harmony);
            view.put("seasonBonus", seasonBonus);
            view.put("stylePreferenceBonus", prefBonus);
            view.put("sortScore", total);
            view.put("reason", anchorColor == null
                    ? "从我的衣物里挑第一件" + categoryLabel(cat)
                    : "与" + WardrobeService.colorName(anchorColor) + "的协调度 " + harmony);
            scored.add(view);
        }
        scored.sort(Comparator
                .comparing((Map<String, Object> m) -> (Integer) m.get("sortScore"), Comparator.reverseOrder())
                .thenComparing(m -> (Long) m.get("itemId"), Comparator.reverseOrder()));

        long[] after = decodeCursor(cursor);
        List<Map<String, Object>> page = new ArrayList<>();
        Map<String, Object> last = null;
        for (Map<String, Object> m : scored) {
            long sortScore = ((Integer) m.get("sortScore")).longValue();
            long itemId = (Long) m.get("itemId");
            if (after != null && !isBefore(after, sortScore, itemId)) {
                continue;
            }
            if (page.size() >= pageSize) {
                break;
            }
            page.add(m);
            last = m;
        }

        String nextCursor = null;
        if (last != null && page.size() == pageSize) {
            nextCursor = encodeCursor(((Integer) last.get("sortScore")).longValue(), (Long) last.get("itemId"));
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("list", page);
        data.put("nextCursor", nextCursor);
        data.put("anchorColor", anchorColor);
        data.put("anchorItemId", anchor == null ? null : anchor.getId());
        data.put("category", cat);
        data.put("season", season);
        return data;
    }

    /* ---------------- 内部工具 ---------------- */

    /** 锚点衣物：显式传入则校验归属；未传时自动取我的同品类在穿衣物中最先创建的一件 */
    private WardrobeItem resolveAnchor(Long topItemId, String owner) {
        if (topItemId != null) {
            WardrobeItem item = itemMapper.findById(topItemId);
            if (item != null && UserContext.OWNER_USER.equals(item.getOwnerType())
                    && owner.equals(item.getOwnerId())) {
                return item;
            }
            return null;
        }
        List<WardrobeItem> tops = itemMapper.listForMatch(UserContext.OWNER_USER, owner, "TOP",
                WardrobeItem.STATUS_ACTIVE, 1);
        return tops.isEmpty() ? null : tops.get(0);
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

    private int seasonBonus(String itemSeason, String current) {
        if (itemSeason == null) {
            return 0;
        }
        if ("ALL".equalsIgnoreCase(itemSeason)) {
            return 4;
        }
        return itemSeason.equalsIgnoreCase(current) ? 6 : 0;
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

    private String encodeCursor(long score, long id) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString((score + ":" + id).getBytes(StandardCharsets.UTF_8));
    }

    private long[] decodeCursor(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return null;
        }
        try {
            String raw = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            String[] parts = raw.split(":");
            return new long[]{Long.parseLong(parts[0]), Long.parseLong(parts[1])};
        } catch (Exception ex) {
            return null;
        }
    }

    /** 排序为 score DESC, id DESC：只有严格小于游标的项才继续翻页 */
    private boolean isBefore(long[] after, long score, long id) {
        if (score != after[0]) {
            return score < after[0];
        }
        return id < after[1];
    }
}

package com.example.fashion.wardrobe.service;

import com.example.fashion.common.UserContext;
import com.example.fashion.wardrobe.repository.StylePreferenceMapper;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 风格 DNA：把用户对 (颜色,品类) 的反馈权重转成候选排序加成 */
@Service
public class StylePreferenceService {

    private final StylePreferenceMapper mapper;

    public StylePreferenceService(StylePreferenceMapper mapper) {
        this.mapper = mapper;
    }

    /** 未登录/无偏好返回 0，不影响既有颜色协调排序 */
    public int bonus(String colorCode, String category) {
        Long userId = UserContext.userId();
        if (userId == null || colorCode == null || category == null) return 0;
        Map<String, Integer> scores = scoreMap();
        Integer score = scores.get(colorCode + "|" + category);
        return score == null ? 0 : Math.max(-20, Math.min(20, score * 2));
    }

    public Map<String, Integer> scoreMap() {
        Long userId = UserContext.userId();
        Map<String, Integer> result = new LinkedHashMap<>();
        if (userId == null) return result;
        for (Map<String, Object> row : mapper.findByUser(userId)) {
            result.put(String.valueOf(row.get("colorCode")) + "|" + String.valueOf(row.get("category")),
                    ((Number) row.get("score")).intValue());
        }
        return result;
    }

    /** LIKE +2 / DISLIKE -1，可改反馈：先撤销旧权重再写新权重 */
    public void applyFeedback(String oldFeedback, String newFeedback, List<String> colors, List<String> categories) {
        Long userId = UserContext.userId();
        if (userId == null) return;
        int colorCount = Math.min(colors.size(), categories.size());
        for (int i = 0; i < colorCount; i++) {
            if (oldFeedback != null) {
                int delta = "LIKE".equals(oldFeedback) ? -2 : 1;
                change(userId, colors.get(i), categories.get(i), delta);
            }
            int newDelta = "LIKE".equals(newFeedback) ? 2 : -1;
            change(userId, colors.get(i), categories.get(i), newDelta);
        }
    }

    private void change(Long userId, String color, String category, int delta) {
        if (mapper.addScore(userId, color, category, delta) == 0) {
            mapper.insert(userId, color, category, delta);
        }
    }
}

package com.example.fashion.ai.tool;

import com.example.fashion.recommend.service.RecommendService;
import com.example.fashion.user.domain.BodyProfile;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * AI 顾问的只读尺码推荐 Tool。底层复用现有策略模式推荐服务，不写数据库、不读取登录态。
 */
@Component
public class SizeRecommendTool {

    private final RecommendService recommendService;

    public SizeRecommendTool(RecommendService recommendService) {
        this.recommendService = recommendService;
    }

    @Tool(name = "recommend_size", description = "只读工具：根据 search_products 返回的商品 id 与身材数据，"
            + "调用本站尺码策略计算推荐尺码。尺码必须来自本工具返回值，禁止自行编造。")
    @SuppressWarnings("unchecked")
    public Map<String, Object> recommend(
            @ToolParam(description = "search_products 返回的商品 id") long productId,
            @ToolParam(description = "身高(cm)，未知传 0", required = false) int height,
            @ToolParam(description = "体重(kg)，未知传 0", required = false) int weight,
            @ToolParam(description = "胸围(cm)，未知传 0", required = false) int bust,
            @ToolParam(description = "腰围(cm)，未知传 0", required = false) int waist,
            @ToolParam(description = "臀围(cm)，未知传 0", required = false) int hip,
            @ToolParam(description = "肩宽(cm)，未知传 0", required = false) int shoulder) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("productId", productId);
        try {
            BodyProfile profile = new BodyProfile();
            profile.setHeight(decimal(height));
            profile.setWeight(decimal(weight));
            profile.setBust(decimal(bust));
            profile.setWaist(decimal(waist));
            profile.setHip(decimal(hip));
            profile.setShoulder(decimal(shoulder));

            Map<String, Object> data = recommendService.recommend(productId, profile);
            Map<String, Object> recommended = (Map<String, Object>) data.get("recommended");
            result.put("sizeLabel", recommended == null ? null : recommended.get("sizeLabel"));
            result.put("matchScore", recommended == null ? null : recommended.get("matchScore"));
            result.put("fitStatus", recommended == null ? null : recommended.get("fitStatus"));
            result.put("fitLabel", recommended == null ? null : recommended.get("fitLabel"));
            result.put("stock", recommended == null ? null : recommended.get("stock"));
            result.put("price", recommended == null ? null : recommended.get("price"));
            result.put("degrade", data.get("degrade"));
            result.put("message", data.get("message"));
            result.put("strategy", data.get("strategy"));

            List<Map<String, Object>> candidates = (List<Map<String, Object>>) data.get("candidates");
            if (candidates != null) {
                result.put("candidates", candidates.stream().limit(3).map(c -> Map.of(
                        "sizeLabel", String.valueOf(c.get("sizeLabel")),
                        "fitStatus", String.valueOf(c.get("fitStatus")))).toList());
            }
            if (Boolean.TRUE.equals(data.get("degrade"))) {
                result.put("tip", "仅提供身高体重时使用通用尺码；补充胸围/腰围/臀围后可获得精准推荐");
            }
        } catch (RuntimeException ex) {
            result.put("error", "尺码工具未能计算：" + ex.getMessage());
        }
        return result;
    }

    private BigDecimal decimal(int value) {
        return value > 0 ? BigDecimal.valueOf(value) : null;
    }
}

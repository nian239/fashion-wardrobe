package com.example.fashion.recommend.strategy;

import com.example.fashion.recommend.service.RecommendParams;
import com.example.fashion.user.domain.BodyProfile;

/**
 * 策略入参：身材档案 + 参数配置，策略实现不依赖任何 HTTP 或数据库类型。
 */
public record RecommendContext(BodyProfile profile, RecommendParams params) {

    public boolean hasBody() {
        return profile != null
                && profile.getBust() != null
                && profile.getWaist() != null
                && profile.getHip() != null;
    }

    public String fitPreference() {
        if (profile == null || profile.getFitPreference() == null) {
            return "FIT";
        }
        return profile.getFitPreference();
    }
}

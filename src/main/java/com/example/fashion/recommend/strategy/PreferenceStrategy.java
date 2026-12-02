package com.example.fashion.recommend.strategy;

import com.example.fashion.product.domain.SizeSpec;
import com.example.fashion.recommend.model.SkuMatch;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * 第二层：偏好加权。
 * 在硬性过滤得到的基础分上，按用户"宽松/修身"偏好调整：
 *  - 偏好宽松：尺码越比身材宽松得分越高；
 *  - 偏好修身：尺码越贴合（略紧）得分越高；
 *  - 偏好正常：偏离身材越小越好。
 */
@Component
@Order(20)
public class PreferenceStrategy implements SizeRecommendStrategy {

    @Override
    public String code() {
        return "PREFERENCE";
    }

    @Override
    public boolean supports(RecommendContext ctx) {
        return ctx.hasBody();
    }

    @Override
    public void apply(SizeSpec spec, SkuMatch match, RecommendContext ctx) {
        if (spec == null || spec.getChestMin() == null || spec.getChestMax() == null
                || ctx.profile().getBust() == null) {
            return;
        }
        double bodyBust = ctx.profile().getBust().doubleValue();
        double specCenter = (spec.getChestMin().doubleValue() + spec.getChestMax().doubleValue()) / 2;
        double roominess = specCenter - bodyBust;
        double bonusCap = ctx.params().getPreferenceBonus();
        double bonus;

        switch (ctx.fitPreference()) {
            case "LOOSE" -> bonus = clamp(roominess / 2.0, -bonusCap, bonusCap);
            case "TIGHT" -> bonus = clamp(-roominess / 2.0, -bonusCap, bonusCap);
            default -> bonus = clamp(3.0 - Math.abs(roominess), -bonusCap, bonusCap);
        }

        int score = (int) Math.round(clamp(match.getScore() + bonus, 0, 100));
        match.setScore(score);
        match.getAppliedStrategies().add(code());
    }

    private double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }
}

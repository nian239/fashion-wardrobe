package com.example.fashion.recommend.strategy;

import com.example.fashion.product.domain.SizeSpec;
import com.example.fashion.recommend.model.DimResult;
import com.example.fashion.recommend.model.FitStatus;
import com.example.fashion.recommend.model.SkuMatch;
import com.example.fashion.user.domain.BodyProfile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * 第一层：三围硬性过滤。
 * 把身材各维度与 SKU 尺码区间逐一比对，得到"合身/偏紧/偏松/不可穿"与基础匹配分：
 *  - 落在区间内：按偏离区间中心的程度给分（越居中越高）；
 *  - 超出上界且超过容差：判定不可穿（例如胸围远超尺码上限）；
 *  - 低于下界：偏松，按超出量扣分。
 */
@Component
@Order(10)
public class BodyMeasureStrategy implements SizeRecommendStrategy {

    @Override
    public String code() {
        return "BODY_MEASURE";
    }

    @Override
    public boolean supports(RecommendContext ctx) {
        return ctx.hasBody();
    }

    @Override
    public void apply(SizeSpec spec, SkuMatch match, RecommendContext ctx) {
        if (spec == null) {
            match.getAppliedStrategies().add(code());
            match.setScore(55);
            return;
        }
        BodyProfile p = ctx.profile();
        double tightTol = ctx.params().getTightTolerance();
        double looseTol = ctx.params().getLooseTolerance();

        List<Dim> dims = List.of(
                new Dim("chest", "胸围", p.getBust(), spec.getChestMin(), spec.getChestMax(), ctx.params().getWeightChest()),
                new Dim("waist", "腰围", p.getWaist(), spec.getWaistMin(), spec.getWaistMax(), ctx.params().getWeightWaist()),
                new Dim("hip", "臀围", p.getHip(), spec.getHipMin(), spec.getHipMax(), ctx.params().getWeightHip()),
                new Dim("shoulder", "肩宽", p.getShoulder(), spec.getShoulderMin(), spec.getShoulderMax(), ctx.params().getWeightShoulder()));

        List<DimResult> results = new ArrayList<>();
        double weightedSum = 0;
        double weightTotal = 0;
        boolean fatal = false;
        boolean tight = false;
        boolean loose = false;

        for (Dim d : dims) {
            if (d.body() == null || d.min() == null || d.max() == null) {
                continue;
            }
            double body = d.body().doubleValue();
            double min = d.min().doubleValue();
            double max = d.max().doubleValue();
            double center = (min + max) / 2;
            double half = Math.max((max - min) / 2, 2.5);
            double dev = Math.abs(body - center);
            double dimScore = 100 - Math.min(45, dev / half * 30);
            String status = "OK";
            BigDecimal delta = BigDecimal.ZERO;

            if (body > max) {
                double over = body - max;
                delta = BigDecimal.valueOf(over).setScale(1, RoundingMode.HALF_UP);
                if (over > tightTol) {
                    status = "UNWEARABLE";
                    fatal = true;
                } else {
                    status = "TIGHT";
                    tight = true;
                }
                dimScore -= 12;
            } else if (body < min) {
                double under = min - body;
                delta = BigDecimal.valueOf(under).setScale(1, RoundingMode.HALF_UP);
                status = "LOOSE";
                loose = true;
                dimScore -= under > looseTol ? 25 : 8;
            }

            results.add(new DimResult(d.key(), d.label(), d.body(), d.min(), d.max(), status, delta));
            weightedSum += clamp(dimScore) * d.weight();
            weightTotal += d.weight();
        }

        match.setDims(results);
        if (weightTotal == 0) {
            match.setScore(55);
            match.getAppliedStrategies().add(code());
            return;
        }
        int score = (int) Math.round(weightedSum / weightTotal);
        if (fatal) {
            match.setFitStatus(FitStatus.UNWEARABLE);
            score = Math.max(0, score - 45);
        } else if (tight) {
            match.setFitStatus(FitStatus.TIGHT);
        } else if (loose) {
            match.setFitStatus(FitStatus.LOOSE);
        } else {
            match.setFitStatus(FitStatus.SUITABLE);
        }
        match.setScore(score);
        match.getAppliedStrategies().add(code());
    }

    private double clamp(double v) {
        return Math.max(0, Math.min(100, v));
    }

    private record Dim(String key, String label, BigDecimal body, BigDecimal min, BigDecimal max, double weight) {
    }
}

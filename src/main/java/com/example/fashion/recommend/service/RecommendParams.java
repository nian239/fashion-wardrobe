package com.example.fashion.recommend.service;

import com.example.fashion.admin.repository.AppConfigMapper;
import org.springframework.stereotype.Component;

/**
 * 推荐容差参数：由管理员在后台配置，存 app_config 表，带内存缓存与失效刷新。
 * 参数含义（cm）：
 *  - tightTolerance：身材超出尺码上界多少以内仍算"偏紧"（超出更多则判"不可穿"）
 *  - looseTolerance：身材低于尺码下界多少以内仍算"偏松"可接受
 *  - weight*：各维度在三围匹配中的权重
 *  - preferenceBonus：偏好加权最大增减分
 */
@Component
public class RecommendParams {

    public static final String K_TIGHT = "recommend.tight_tolerance";
    public static final String K_LOOSE = "recommend.loose_tolerance";
    public static final String K_W_CHEST = "recommend.weight.chest";
    public static final String K_W_WAIST = "recommend.weight.waist";
    public static final String K_W_HIP = "recommend.weight.hip";
    public static final String K_W_SHOULDER = "recommend.weight.shoulder";
    public static final String K_BONUS = "recommend.preference_bonus";

    private final AppConfigMapper configMapper;

    private volatile Snapshot cache;
    private volatile long cachedAt;

    public RecommendParams(AppConfigMapper configMapper) {
        this.configMapper = configMapper;
    }

    public record Snapshot(double tightTolerance, double looseTolerance,
                           double weightChest, double weightWaist, double weightHip, double weightShoulder,
                           double preferenceBonus) {
    }

    public static Snapshot defaults() {
        return new Snapshot(3.0, 8.0, 0.35, 0.30, 0.25, 0.10, 8.0);
    }

    public Snapshot snapshot() {
        long now = System.currentTimeMillis();
        Snapshot local = cache;
        if (local != null && now - cachedAt < 30_000) {
            return local;
        }
        Snapshot fresh = load();
        cache = fresh;
        cachedAt = now;
        return fresh;
    }

    private Snapshot load() {
        Snapshot d = defaults();
        try {
            return new Snapshot(
                    num(K_TIGHT, d.tightTolerance()),
                    num(K_LOOSE, d.looseTolerance()),
                    num(K_W_CHEST, d.weightChest()),
                    num(K_W_WAIST, d.weightWaist()),
                    num(K_W_HIP, d.weightHip()),
                    num(K_W_SHOULDER, d.weightShoulder()),
                    num(K_BONUS, d.preferenceBonus()));
        } catch (Exception ex) {
            // 配置缺失/格式错误时降级为默认值，绝不因参数问题阻断商品详情
            return d;
        }
    }

    private double num(String key, double fallback) {
        String raw = configMapper.findValue(key);
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Double.parseDouble(raw.trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    public void invalidate() {
        cache = null;
        cachedAt = 0;
    }

    public double getTightTolerance() {
        return snapshot().tightTolerance();
    }

    public double getLooseTolerance() {
        return snapshot().looseTolerance();
    }

    public double getPreferenceBonus() {
        return snapshot().preferenceBonus();
    }

    public double getWeightChest() {
        return snapshot().weightChest();
    }

    public double getWeightWaist() {
        return snapshot().weightWaist();
    }

    public double getWeightHip() {
        return snapshot().weightHip();
    }

    public double getWeightShoulder() {
        return snapshot().weightShoulder();
    }
}

package com.example.fashion.recommend.strategy;

import com.example.fashion.product.domain.SizeSpec;
import com.example.fashion.recommend.model.SkuMatch;

/**
 * 尺码推荐策略族接口。
 * 实现类按 bean 顺序串成责任链：硬性过滤 → 偏好加权 →（预留）历史修正。
 * 新增策略只需实现本接口并注册为 Spring Bean，不改任何调用方代码。
 */
public interface SizeRecommendStrategy {

    /** 策略编码，用于日志与前端说明 */
    String code();

    /** 是否参与本次计算（例如历史策略在无历史数据时不参与） */
    default boolean supports(RecommendContext ctx) {
        return true;
    }

    /**
     * 计算或修正单个 SKU 的匹配度。
     *
     * @param spec  SKU 的结构化尺码规格
     * @param match 待修正的匹配结果
     * @param ctx   身材档案与参数
     */
    void apply(SizeSpec spec, SkuMatch match, RecommendContext ctx);
}

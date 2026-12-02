package com.example.fashion.recommend.strategy;

import com.example.fashion.product.domain.SizeSpec;
import com.example.fashion.recommend.model.SkuMatch;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * 第三层（预留实现）：历史购买/退换修正。
 * 当前无历史数据来源，supports() 恒为 false，因此不影响推荐结果；
 * 后续接入订单退换货记录后，只需在此填充逻辑，调用方无需改动。
 */
@Component
@Order(30)
public class HistoryStrategy implements SizeRecommendStrategy {

    @Override
    public String code() {
        return "HISTORY";
    }

    @Override
    public boolean supports(RecommendContext ctx) {
        // 预留：接入历史尺码数据后改为按用户维度判断
        return false;
    }

    @Override
    public void apply(SizeSpec spec, SkuMatch match, RecommendContext ctx) {
        // 预留扩展点：如"该用户上次购买 M 码偏紧，本次同款加权 L 码"
    }
}

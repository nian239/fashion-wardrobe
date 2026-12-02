package com.example.fashion.recommend.service;

import com.example.fashion.common.BizException;
import com.example.fashion.common.UserContext;
import com.example.fashion.product.domain.Product;
import com.example.fashion.product.domain.ProductSku;
import com.example.fashion.product.domain.SizeSpec;
import com.example.fashion.product.repository.ProductMapper;
import com.example.fashion.product.repository.ProductSkuMapper;
import com.example.fashion.product.repository.SizeSpecMapper;
import com.example.fashion.recommend.model.FitStatus;
import com.example.fashion.recommend.model.SkuMatch;
import com.example.fashion.recommend.strategy.RecommendContext;
import com.example.fashion.recommend.strategy.SizeRecommendStrategy;
import com.example.fashion.user.domain.BodyProfile;
import com.example.fashion.user.repository.BodyProfileMapper;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 尺码适配推荐：三层策略串联 + 降级处理。
 * 未填身材档案时降级为"通用推荐"（默认中间码 + 提示完善档案），不阻断商详页。
 */
@Service
public class RecommendService {

    private final ProductMapper productMapper;
    private final ProductSkuMapper skuMapper;
    private final SizeSpecMapper sizeSpecMapper;
    private final BodyProfileMapper bodyProfileMapper;
    private final RecommendParams params;
    private final List<SizeRecommendStrategy> strategies;

    public RecommendService(ProductMapper productMapper, ProductSkuMapper skuMapper,
                            SizeSpecMapper sizeSpecMapper, BodyProfileMapper bodyProfileMapper,
                            RecommendParams params, List<SizeRecommendStrategy> strategies) {
        this.productMapper = productMapper;
        this.skuMapper = skuMapper;
        this.sizeSpecMapper = sizeSpecMapper;
        this.bodyProfileMapper = bodyProfileMapper;
        this.params = params;
        // Spring 已按 @Order 排好序：BODY_MEASURE(10) → PREFERENCE(20) → HISTORY(30,预留)
        this.strategies = strategies;
    }

    public Map<String, Object> recommend(Long productId) {
        BodyProfile profile = UserContext.loggedIn() ? bodyProfileMapper.findByUserId(UserContext.userId()) : null;
        return recommend(productId, profile, false);
    }

    /**
     * AI 顾问专用：用调用方显式传入的身材档案计算尺码，不读取登录态 ThreadLocal。
     * 这样异步执行 AI 调用时也能得到确定结果，且不会把用户信息写回数据库。
     */
    public Map<String, Object> recommend(Long productId, BodyProfile profile) {
        return recommend(productId, profile, true);
    }

    private Map<String, Object> recommend(Long productId, BodyProfile profile, boolean explicitProfile) {
        if (productId == null) {
            throw new BizException("请指定商品");
        }
        Product product = productMapper.findById(productId);
        if (product == null) {
            throw BizException.notFound("商品不存在");
        }
        List<ProductSku> skus = skuMapper.findByProductId(productId);
        if (skus.isEmpty()) {
            throw new BizException("该商品暂无可售尺码");
        }
        Map<Long, SizeSpec> specMap = sizeSpecMapper.findBySkuIds(skus.stream().map(ProductSku::getId).toList())
                .stream().collect(Collectors.toMap(SizeSpec::getSkuId, Function.identity()));

        boolean complete = profile != null && profile.getBust() != null
                && profile.getWaist() != null && profile.getHip() != null;

        List<SkuMatch> matches = new ArrayList<>();
        if (complete) {
            RecommendContext ctx = new RecommendContext(profile, params);
            for (ProductSku sku : skus) {
                SkuMatch match = baseMatch(sku);
                SizeSpec spec = specMap.get(sku.getId());
                for (SizeRecommendStrategy strategy : strategies) {
                    if (strategy.supports(ctx)) {
                        strategy.apply(spec, match, ctx);
                    }
                }
                matches.add(match);
            }
        } else {
            // 降级：无档案时给中间码，避免空白结果
            matches = degrade(skus, "完善身材档案后可获得精准尺码推荐");
        }

        matches.sort(Comparator
                .comparing((SkuMatch m) -> m.getFitStatus() == FitStatus.UNWEARABLE ? 1 : 0)
                .thenComparing((SkuMatch m) -> (m.getStock() != null && m.getStock() > 0) ? 0 : 1)
                .thenComparing(SkuMatch::getScore, Comparator.reverseOrder()));

        SkuMatch best = matches.get(0);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("degrade", !complete);
        data.put("profileComplete", complete);
        data.put("message", complete
                ? "已按你的身材档案与穿着偏好计算匹配度"
                : "尚未完善身材档案，当前为通用尺码推荐");
        data.put("recommended", view(best));
        data.put("candidates", matches.stream().map(this::view).toList());
        data.put("strategy", strategies.stream().filter(s -> complete ? s.supports(new RecommendContext(profile, params)) : false)
                .map(SizeRecommendStrategy::code).toList());
        data.put("tolerance", Map.of(
                "tight", params.getTightTolerance(),
                "loose", params.getLooseTolerance()));
        // D-1：三态引导（游客 / 已登录未填档案 / 已填档案），前端据此渲染而非只给一行链接
        String guideState = explicitProfile ? (complete ? "READY" : "PROFILE_MISSING")
                : (!UserContext.loggedIn() ? "GUEST" : (complete ? "READY" : "PROFILE_MISSING"));
        data.put("guideState", guideState);
        data.put("guide", guide(guideState, productId));
        return data;
    }

    /** D-1 引导卡片文案：浅金底、价值说明 + 便捷入口；已填档案返回空 Map。 */
    private Map<String, Object> guide(String state, Long productId) {
        Map<String, Object> g = new LinkedHashMap<>();
        g.put("state", state);
        if ("GUEST".equals(state)) {
            g.put("title", "想要更合身的推荐？");
            g.put("content", "填写身高体重，我们帮你算出最适合你的尺码");
            g.put("action", "登录并填写档案 →");
            g.put("redirect", "/login.html?from=/product.html?id=" + productId);
        } else if ("PROFILE_MISSING".equals(state)) {
            g.put("title", "填个身材，推荐更准");
            g.put("content", "只需身高体重两个数字，即可获得专属尺码建议");
            g.put("action", "去填写 →");
            g.put("redirect", "/profile.html?redirect=/product.html?id=" + productId);
        }
        return g;
    }

    private SkuMatch baseMatch(ProductSku sku) {
        SkuMatch match = new SkuMatch();
        match.setSkuId(sku.getId());
        match.setSizeLabel(sku.getSizeLabel());
        match.setPrice(sku.getPrice());
        match.setStock(sku.getStock());
        return match;
    }

    private List<SkuMatch> degrade(List<ProductSku> skus, String unusedMessage) {
        List<SkuMatch> list = new ArrayList<>();
        int mid = skus.size() / 2;
        for (int i = 0; i < skus.size(); i++) {
            ProductSku sku = skus.get(i);
            SkuMatch match = baseMatch(sku);
            match.setFitStatus(FitStatus.SUITABLE);
            match.setScore(i == mid ? 60 : 52);
            match.getAppliedStrategies().add("GENERIC");
            list.add(match);
        }
        return list;
    }

    private Map<String, Object> view(SkuMatch match) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("skuId", match.getSkuId());
        view.put("sizeLabel", match.getSizeLabel());
        view.put("matchScore", match.getScore());
        view.put("fitStatus", match.getFitStatus().name());
        view.put("fitLabel", match.getFitLabel());
        view.put("stock", match.getStock());
        view.put("price", match.getPrice());
        view.put("dims", match.getDims());
        view.put("strategies", match.getAppliedStrategies());
        return view;
    }
}

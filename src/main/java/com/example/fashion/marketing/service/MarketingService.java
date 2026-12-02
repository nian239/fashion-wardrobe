package com.example.fashion.marketing.service;

import com.example.fashion.common.BizException;
import com.example.fashion.common.UserContext;
import com.example.fashion.marketing.repository.MarketingMapper;
import com.example.fashion.merchant.domain.Merchant;
import com.example.fashion.merchant.service.MerchantService;
import com.example.fashion.order.domain.CartItem;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 本地营销引擎：优惠券 / 满减 / 折扣 / 秒杀 / 拼团，选最优一项，不叠加 */
@Service
public class MarketingService {

    public static final String TYPE_COUPON = "COUPON";
    public static final String TYPE_FULL_REDUCTION = "FULL_REDUCTION";
    public static final String TYPE_DISCOUNT = "DISCOUNT";
    public static final String TYPE_FLASH_SALE = "FLASH_SALE";
    public static final String TYPE_GROUP_BUY = "GROUP_BUY";

    /** 优惠解析结果：discount=立减金额，campaignId/couponId 可为 null */
    public record Promotion(Long campaignId, Long couponId, String type, String name, BigDecimal discount) {
        public static final Promotion NONE = new Promotion(null, null, "NONE", "无优惠", BigDecimal.ZERO);
    }

    private final MarketingMapper mapper;
    private final MerchantService merchantService;

    public MarketingService(MarketingMapper mapper, MerchantService merchantService) {
        this.mapper = mapper;
        this.merchantService = merchantService;
    }

    /* ---------------- 商家配置 ---------------- */

    public Map<String, Object> createCampaign(Long merchantUserId, Map<String, Object> body) {
        Merchant merchant = merchantService.requireMerchant(merchantUserId);
        String name = str(body.get("name"));
        String type = str(body.get("type"));
        if (name == null || type == null) throw new BizException("活动名称与类型不能为空");
        if (!List.of(TYPE_COUPON, TYPE_FULL_REDUCTION, TYPE_DISCOUNT, TYPE_FLASH_SALE, TYPE_GROUP_BUY).contains(type)) {
            throw new BizException("不支持的活动类型：" + type);
        }
        BigDecimal discount = dec(body.get("discount")).orElse(BigDecimal.ZERO);
        BigDecimal rate = dec(body.get("discountRate")).orElse(null);
        BigDecimal threshold = dec(body.get("threshold")).orElse(BigDecimal.ZERO);
        Integer groupSize = body.get("groupSize") == null ? 2 : ((Number) body.get("groupSize")).intValue();
        Long productId = body.get("productId") == null ? null : ((Number) body.get("productId")).longValue();
        LocalDateTime start = body.get("startAt") == null ? LocalDateTime.now()
                : LocalDateTime.parse(str(body.get("startAt")));
        LocalDateTime end = body.get("endAt") == null ? start.plusDays(7)
                : LocalDateTime.parse(str(body.get("endAt")));
        if (!end.isAfter(start)) throw new BizException("结束时间必须晚于开始时间");
        if (TYPE_DISCOUNT.equals(type) && (rate == null || rate.compareTo(BigDecimal.ZERO) <= 0
                || rate.compareTo(new BigDecimal("100")) >= 0)) {
            throw new BizException("折扣率应在 0-100 之间，例如 85 表示 8.5 折");
        }
        if (!TYPE_DISCOUNT.equals(type) && discount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BizException("优惠金额必须大于 0");
        }
        mapper.insertCampaign(merchant.getId(), productId, name, type, discount, rate, threshold, groupSize, start, end);
        return Map.of("created", 1);
    }

    public List<Map<String, Object>> merchantCampaigns(Long merchantUserId) {
        Merchant merchant = merchantService.requireMerchant(merchantUserId);
        return mapper.listByMerchant(merchant.getId());
    }

    public int updateCampaignStatus(Long merchantUserId, Long campaignId, String status) {
        Merchant merchant = merchantService.requireMerchant(merchantUserId);
        if (!List.of("ENABLED", "DISABLED").contains(status)) throw new BizException("状态不合法");
        return mapper.updateCampaignStatus(campaignId, merchant.getId(), status);
    }

    /* ---------------- 买家侧 ---------------- */

    public List<Map<String, Object>> activeCampaigns(Long productId) {
        return mapper.activeCampaigns(productId);
    }

    @Transactional
    public Map<String, Object> claimCoupon(Long userId, Long campaignId) {
        Map<String, Object> campaign = mapper.findCampaign(campaignId);
        if (campaign == null) throw BizException.notFound("优惠券不存在");
        java.sql.Timestamp end = (java.sql.Timestamp) campaign.get("end_at");
        if (end == null || end.toLocalDateTime().isBefore(LocalDateTime.now())) {
            throw new BizException("优惠券已过期");
        }
        try {
            mapper.claimCoupon(userId, campaignId);
        } catch (org.springframework.dao.DuplicateKeyException e) {
            throw BizException.conflict("已领取过该优惠券");
        }
        return Map.of("claimed", 1);
    }

    public List<Map<String, Object>> myCoupons() {
        return mapper.myCoupons(UserContext.userId());
    }

    /* ---------------- 优惠计算 ---------------- */

    /** 从购物车条目中计算最优优惠； userId 为 null 时只算活动、不算优惠券 */
    public Promotion bestPromotion(Long userId, BigDecimal subtotal, List<CartItem> items) {
        if (subtotal == null || subtotal.compareTo(BigDecimal.ZERO) <= 0) return Promotion.NONE;
        List<Map<String, Object>> campaigns = mapper.activeCampaigns(null);
        List<Map<String, Object>> coupons = userId == null ? List.of() : mapper.myCoupons(userId);
        Promotion best = Promotion.NONE;

        for (Map<String, Object> c : campaigns) {
            Long campaignId = ((Number) c.get("id")).longValue();
            String type = String.valueOf(c.get("type"));
            String name = String.valueOf(c.get("name"));
            BigDecimal discount = BigDecimal.ZERO;

            switch (type) {
                case TYPE_FULL_REDUCTION -> {
                    BigDecimal threshold = dec(c.get("threshold")).orElse(BigDecimal.ZERO);
                    if (subtotal.compareTo(threshold) >= 0) {
                        discount = dec(c.get("discount")).orElse(BigDecimal.ZERO);
                    }
                }
                case TYPE_DISCOUNT -> {
                    BigDecimal rate = dec(c.get("discount_rate")).orElse(BigDecimal.ZERO);
                    discount = subtotal.multiply(BigDecimal.valueOf(100).subtract(rate))
                            .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                }
                case TYPE_FLASH_SALE, TYPE_GROUP_BUY -> {
                    Long target = c.get("product_id") == null ? null : ((Number) c.get("product_id")).longValue();
                    BigDecimal targetPrice = dec(c.get("discount")).orElse(BigDecimal.ZERO);
                    if (target != null && targetPrice.compareTo(BigDecimal.ZERO) > 0 && items != null) {
                        for (CartItem item : items) {
                            if (target.equals(item.getProductId()) && item.getPrice() != null
                                    && item.getPrice().compareTo(targetPrice) > 0) {
                                discount = discount.add(item.getPrice().subtract(targetPrice)
                                        .multiply(BigDecimal.valueOf(item.getQuantity())));
                            }
                        }
                    }
                }
                case TYPE_COUPON -> {
                    for (Map<String, Object> coupon : coupons) {
                        Long couponCampaign = ((Number) coupon.get("id")).longValue();
                        if (couponCampaign.equals(campaignId)) {
                            discount = dec(c.get("discount")).orElse(BigDecimal.ZERO);
                            BigDecimal threshold = dec(c.get("threshold")).orElse(BigDecimal.ZERO);
                            if (subtotal.compareTo(threshold) < 0) discount = BigDecimal.ZERO;
                            if (discount.compareTo(BigDecimal.ZERO) > 0) {
                                best = better(best, new Promotion(campaignId,
                                        ((Number) coupon.get("couponId")).longValue(), type, name, discount));
                            }
                            break;
                        }
                    }
                }
                default -> { /* 忽略未知类型 */ }
            }
            if (discount.compareTo(BigDecimal.ZERO) > 0) {
                best = better(best, new Promotion(campaignId, null, type, name, discount));
            }
        }
        return best.discount().min(subtotal).compareTo(BigDecimal.ZERO) > 0
                ? new Promotion(best.campaignId(), best.couponId(), best.type(), best.name(),
                        best.discount().min(subtotal))
                : Promotion.NONE;
    }

    private Promotion better(Promotion current, Promotion candidate) {
        return candidate.discount().compareTo(current.discount()) > 0 ? candidate : current;
    }

    @Transactional
    public void consume(Promotion promotion, Long userId, Long orderId) {
        if (promotion == null || promotion.discount().compareTo(BigDecimal.ZERO) <= 0 || promotion.couponId() == null) {
            return;
        }
        mapper.useCoupon(promotion.couponId(), userId, orderId);
    }

    public void saveOrderPromotion(Long orderId, Promotion promotion) {
        if (promotion == null || promotion.discount().compareTo(BigDecimal.ZERO) <= 0) return;
        mapper.insertOrderPromotion(orderId, promotion.campaignId(), promotion.couponId(),
                promotion.type(), promotion.name(), promotion.discount());
    }

    private String str(Object value) {
        return value == null ? null : String.valueOf(value).trim();
    }

    private java.util.Optional<BigDecimal> dec(Object value) {
        if (value == null) return java.util.Optional.empty();
        if (value instanceof Number n) return java.util.Optional.of(new BigDecimal(n.toString()));
        try {
            return java.util.Optional.of(new BigDecimal(String.valueOf(value)));
        } catch (Exception e) {
            return java.util.Optional.empty();
        }
    }
}

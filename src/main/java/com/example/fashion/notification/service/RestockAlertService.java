package com.example.fashion.notification.service;

import com.example.fashion.product.domain.Product;
import com.example.fashion.product.domain.ProductSku;
import com.example.fashion.product.repository.ProductMapper;
import com.example.fashion.product.repository.ProductSkuMapper;
import com.example.fashion.wardrobe.repository.WishlistMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/**
 * 尺码到货提醒的事件钩子（设计 03 功能①）。
 * <p>
 * 只在库存 0 → 有货的跳变时触发；通知中心按同用户 + 同商品 + 同尺码做 24h 限流，
 * 这里只在真的生成通知后才更新 last_alert_at，避免把被限流的次数误记为已提醒。
 */
@Service
public class RestockAlertService {

    /** 库存增加来源：只有商家主动补货才属于「到货提醒」语义。 */
    public enum Source {
        /** 商家在商品编辑页主动补货 */
        MERCHANT_RESTOCK,
        /** 订单取消 / 超时 / 退款引发的系统回补，不得打扰订阅用户 */
        ORDER_RESTORE
    }

    private static final Logger log = LoggerFactory.getLogger(RestockAlertService.class);

    private final WishlistMapper wishlistMapper;
    private final NotificationService notificationService;
    private final ProductMapper productMapper;
    private final ProductSkuMapper skuMapper;

    public RestockAlertService(WishlistMapper wishlistMapper, NotificationService notificationService,
                               ProductMapper productMapper, ProductSkuMapper skuMapper) {
        this.wishlistMapper = wishlistMapper;
        this.notificationService = notificationService;
        this.productMapper = productMapper;
        this.skuMapper = skuMapper;
    }

    /**
     * @param source 库存增加来源；仅 {@link Source#MERCHANT_RESTOCK} 会真正发送提醒
     * @return 本次实际发出的提醒条数
     */
    @Transactional
    public int onStockIncreased(Long skuId, int before, int after, Source source) {
        if (source != Source.MERCHANT_RESTOCK) {
            return 0;
        }
        if (before > 0 || after <= 0) {
            return 0;
        }
        ProductSku sku = skuMapper.findById(skuId);
        if (sku == null) {
            return 0;
        }
        Product product = productMapper.findById(sku.getProductId());
        if (product == null) {
            return 0;
        }
        List<Map<String, Object>> watchers = wishlistMapper.findAlertWatchers(skuId);
        int sent = 0;
        for (Map<String, Object> w : watchers) {
            Long userId = parseId(w.get("ownerId"));
            String size = w.get("watchedSize") == null ? null : String.valueOf(w.get("watchedSize"));
            if (userId == null || size == null) {
                continue;
            }
            if (notificationService.notifyRestock(userId, product.getId(), product.getName(), size)) {
                wishlistMapper.touchAlert(String.valueOf(userId), product.getId());
                sent++;
            }
        }
        if (sent > 0) {
            log.info("restock_alert_sent sku={} product={} watchers={}", skuId, product.getId(), sent);
        }
        return sent;
    }

    private Long parseId(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return Long.valueOf(String.valueOf(value));
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}

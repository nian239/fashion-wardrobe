package com.example.fashion.order.service;

import com.example.fashion.admin.repository.AppConfigMapper;
import com.example.fashion.common.BizException;
import com.example.fashion.common.UserContext;
import com.example.fashion.marketing.service.MarketingService;
import com.example.fashion.merchant.domain.Merchant;
import com.example.fashion.merchant.service.MerchantService;
import com.example.fashion.notification.domain.NotificationEvent;
import com.example.fashion.notification.service.NotificationService;
import com.example.fashion.notification.service.RestockAlertService;
import com.example.fashion.order.domain.CartItem;
import com.example.fashion.order.domain.Order;
import com.example.fashion.order.domain.OrderItem;
import com.example.fashion.order.domain.OrderStatus;
import com.example.fashion.order.repository.CartMapper;
import com.example.fashion.order.repository.OrderMapper;
import com.example.fashion.product.domain.Category;
import com.example.fashion.product.domain.Product;
import com.example.fashion.product.domain.ProductSku;
import com.example.fashion.product.repository.ProductMapper;
import com.example.fashion.product.repository.ProductSkuMapper;
import com.example.fashion.wardrobe.domain.WardrobeItem;
import com.example.fashion.wardrobe.repository.WardrobeItemMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import com.example.fashion.common.PageParams;

/**
 * 订单主流程：购物车 → 下单（乐观锁扣库存）→ 模拟支付 → 发货（带物流）→ 收货（衣物自动入库）；支持取消并回补库存。
 * 多步写入在同一事务内，任一 SKU 扣减失败整体回滚，避免超卖与半成品订单。
 */
@Service
    public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);
    private static final int MAX_RETRY = 3;
    /** 进程内订单号序列：保证同秒、同用户的拆单不会碰撞（R-12） */
    private static final AtomicLong ORDER_SEQ = new AtomicLong(0L);

    private final CartMapper cartMapper;
    private final OrderMapper orderMapper;
    private final ProductMapper productMapper;
    private final ProductSkuMapper skuMapper;
    private final MerchantService merchantService;
    private final WardrobeItemMapper wardrobeItemMapper;
    private final NotificationService notificationService;
    private final RestockAlertService restockAlertService;
    private final AppConfigMapper appConfigMapper;
    /** 营销引擎：可能为 null（单测使用旧构造器） */
    private final MarketingService marketingService;

    private static final Pattern DISCOUNT_RULE = Pattern.compile(
            "threshold\\s*:\\s*([0-9]+(?:\\.[0-9]+)?)\\s*,\\s*discount\\s*:\\s*([0-9]+(?:\\.[0-9]+)?)",
            Pattern.CASE_INSENSITIVE);

    /** 兼容旧单测：不启用营销引擎，仍走 app_config 满减 */
    public OrderService(CartMapper cartMapper, OrderMapper orderMapper, ProductMapper productMapper,
                        ProductSkuMapper skuMapper, MerchantService merchantService,
                        WardrobeItemMapper wardrobeItemMapper, NotificationService notificationService,
                        RestockAlertService restockAlertService, AppConfigMapper appConfigMapper) {
        this(cartMapper, orderMapper, productMapper, skuMapper, merchantService, wardrobeItemMapper,
                notificationService, restockAlertService, appConfigMapper, null);
    }

    @Autowired
    public OrderService(CartMapper cartMapper, OrderMapper orderMapper, ProductMapper productMapper,
                        ProductSkuMapper skuMapper, MerchantService merchantService,
                        WardrobeItemMapper wardrobeItemMapper, NotificationService notificationService,
                        RestockAlertService restockAlertService, AppConfigMapper appConfigMapper,
                        MarketingService marketingService) {
        this.cartMapper = cartMapper;
        this.orderMapper = orderMapper;
        this.productMapper = productMapper;
        this.skuMapper = skuMapper;
        this.merchantService = merchantService;
        this.wardrobeItemMapper = wardrobeItemMapper;
        this.notificationService = notificationService;
        this.restockAlertService = restockAlertService;
        this.appConfigMapper = appConfigMapper;
        this.marketingService = marketingService;
    }

    /* ---------------- 购物车 ---------------- */

    @Transactional
    public void addToCart(Long userId, Long skuId, int quantity) {
        if (quantity <= 0 || quantity > 20) {
            throw new BizException("购买数量应在 1-20 之间");
        }
        ProductSku sku = skuMapper.findById(skuId);
        if (sku == null) {
            throw BizException.notFound("尺码不存在");
        }
        if (sku.getEnabled() != null && sku.getEnabled() == 0) {
            throw new BizException("该尺码已停用，请选择其他尺码");
        }
        Product product = productMapper.findById(sku.getProductId());
        if (product == null || !"ON_SALE".equals(product.getStatus())) {
            throw new BizException("商品已下架，无法加入购物车");
        }
        // 售卖侧校验：商家停业（merchant.status != APPROVED）时不可加购
        merchantService.requireMerchantOpen(product.getMerchantId());
        CartItem existing = cartMapper.findByUserAndSku(userId, skuId);
        if (existing == null) {
            CartItem item = new CartItem();
            item.setUserId(userId);
            item.setProductId(sku.getProductId());
            item.setSkuId(skuId);
            item.setQuantity(quantity);
            cartMapper.insert(item);
        } else {
            cartMapper.updateQuantity(existing.getId(), Math.min(existing.getQuantity() + quantity, 20));
        }
    }

    @Transactional(readOnly = true)
    public Map<String, Object> cart(Long userId) {
        List<CartItem> items = cartMapper.listByUser(userId);
        BigDecimal total = items.stream()
                .map(i -> i.getPrice().multiply(BigDecimal.valueOf(i.getQuantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal saved = discountFor(total);
        MarketingService.Promotion promotion = marketingService == null
                ? MarketingService.Promotion.NONE : marketingService.bestPromotion(userId, total, items);
        if (promotion.discount().compareTo(saved) > 0) saved = promotion.discount();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("items", items);
        data.put("totalAmount", total);
        data.put("subtotal", total);
        data.put("discount", saved);
        data.put("promotion", promotion.discount().compareTo(BigDecimal.ZERO) > 0 ? promotion : null);
        data.put("payable", total.subtract(saved));
        data.put("savedText", saved.compareTo(BigDecimal.ZERO) > 0 ? "已省 ¥" + money(saved) : "");
        data.put("nextTierHint", nextTierHint(total));
        data.put("count", items.stream().mapToInt(CartItem::getQuantity).sum());
        return data;
    }

    /** 满减梯度：从 app_config 读取，取商品金额满足的最高一档，单档不叠加 */
    private BigDecimal discountFor(BigDecimal subtotal) {
        BigDecimal best = BigDecimal.ZERO;
        Matcher m = DISCOUNT_RULE.matcher(rulesJson());
        while (m.find()) {
            BigDecimal threshold = new BigDecimal(m.group(1));
            if (subtotal.compareTo(threshold) >= 0) {
                BigDecimal d = new BigDecimal(m.group(2));
                if (d.compareTo(best) > 0) best = d;
            }
        }
        return best.min(subtotal);
    }

    private String nextTierHint(BigDecimal subtotal) {
        BigDecimal minGap = null;
        BigDecimal nextDiscount = null;
        Matcher m = DISCOUNT_RULE.matcher(rulesJson());
        while (m.find()) {
            BigDecimal threshold = new BigDecimal(m.group(1));
            BigDecimal gap = threshold.subtract(subtotal);
            if (gap.compareTo(BigDecimal.ZERO) > 0 && (minGap == null || gap.compareTo(minGap) < 0)) {
                minGap = gap;
                nextDiscount = new BigDecimal(m.group(2));
            }
        }
        return minGap == null ? null : "再买 ¥" + money(minGap) + " 可减 ¥" + money(nextDiscount);
    }

    private String rulesJson() {
        String raw = appConfigMapper.findValue("cart_discount_rules");
        return raw == null ? "" : raw;
    }

    private String money(BigDecimal value) {
        return value.setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    @Transactional
    public void updateCartQuantity(Long userId, Long cartItemId, int quantity) {
        CartItem item = cartMapper.findById(cartItemId);
        if (item == null || !item.getUserId().equals(userId)) {
            throw BizException.forbidden("无权操作该购物车条目");
        }
        cartMapper.updateQuantity(cartItemId, Math.max(1, Math.min(quantity, 20)));
    }

    @Transactional
    public void removeCartItem(Long userId, Long cartItemId) {
        cartMapper.delete(cartItemId, userId);
    }

    /* ---------------- 下单 ---------------- */

    public record CreateOrderReq(String receiverName, String receiverPhone, String receiverAddress,
                                 List<Long> cartItemIds) {
    }

    @Transactional
    public List<Map<String, Object>> createOrder(Long userId, CreateOrderReq req) {
        if (req.receiverName() == null || req.receiverName().isBlank()
                || req.receiverPhone() == null || req.receiverPhone().isBlank()
                || req.receiverAddress() == null || req.receiverAddress().isBlank()) {
            throw new BizException("请完整填写收货人、电话与地址");
        }
        List<CartItem> all = cartMapper.listByUser(userId);
        List<CartItem> chosen = (req.cartItemIds() == null || req.cartItemIds().isEmpty())
                ? all
                : all.stream().filter(i -> req.cartItemIds().contains(i.getId())).toList();
        if (chosen.isEmpty()) {
            throw new BizException("购物车为空，无法下单");
        }
        for (CartItem item : chosen) {
            if (!"ON_SALE".equals(item.getProductStatus())) {
                throw new BizException("商品「" + item.getProductName() + "」已下架，请先移除");
            }
            // 双保险：购物车条目残留时，下单前再校验一次商家营业状态
            Product product = productMapper.findById(item.getProductId());
            if (product == null) {
                throw new BizException("商品「" + item.getProductName() + "」不存在，请先移除");
            }
            merchantService.requireMerchantOpen(product.getMerchantId());
        }

        // 按商家拆单：一个商家一张订单，便于商家独立发货
        Map<Long, List<CartItem>> byMerchant = new LinkedHashMap<>();
        for (CartItem item : chosen) {
            Product product = productMapper.findById(item.getProductId());
            Long merchantId = product == null ? null : product.getMerchantId();
            byMerchant.computeIfAbsent(merchantId, k -> new ArrayList<>()).add(item);
        }

        // R-03：先按整单算总优惠（与购物车页展示口径一致），再按各子单金额占比分摊。
        // 分摊用 BigDecimal，余数全部归最后一个子单，保证各子单优惠之和严格等于整单优惠。
        BigDecimal wholeSubtotal = BigDecimal.ZERO;
        Map<Long, BigDecimal> subtotalByMerchant = new LinkedHashMap<>();
        for (Map.Entry<Long, List<CartItem>> entry : byMerchant.entrySet()) {
            BigDecimal sub = entry.getValue().stream()
                    .map(i -> i.getPrice().multiply(BigDecimal.valueOf(i.getQuantity())))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            subtotalByMerchant.put(entry.getKey(), sub);
            wholeSubtotal = wholeSubtotal.add(sub);
        }
        BigDecimal wholeDiscount = discountFor(wholeSubtotal);
        MarketingService.Promotion promotion = marketingService == null
                ? MarketingService.Promotion.NONE : marketingService.bestPromotion(userId, wholeSubtotal, chosen);
        if (promotion.discount().compareTo(wholeDiscount) > 0) {
            wholeDiscount = promotion.discount();
        } else {
            promotion = MarketingService.Promotion.NONE;
        }
        List<Map<String, Object>> created = new ArrayList<>();
        BigDecimal allocated = BigDecimal.ZERO;
        int index = 0;
        int lastIndex = byMerchant.size() - 1;
        for (Map.Entry<Long, List<CartItem>> entry : byMerchant.entrySet()) {
            BigDecimal sub = subtotalByMerchant.get(entry.getKey());
            BigDecimal share;
            if (index == lastIndex) {
                share = wholeDiscount.subtract(allocated);
            } else if (wholeSubtotal.compareTo(BigDecimal.ZERO) > 0) {
                share = wholeDiscount.multiply(sub).divide(wholeSubtotal, 2, RoundingMode.HALF_UP);
            } else {
                share = BigDecimal.ZERO;
            }
            if (share.compareTo(BigDecimal.ZERO) < 0) {
                share = BigDecimal.ZERO;
            }
            allocated = allocated.add(share);
            created.add(createSingleOrder(userId, entry.getKey(), entry.getValue(), req, share,
                    index == 0 ? promotion : MarketingService.Promotion.NONE));
            index++;
        }
        // 清空已下单的购物车条目
        cartMapper.deleteByIds(userId, chosen.stream().map(CartItem::getId).toList());
        return created;
    }

    private Map<String, Object> createSingleOrder(Long userId, Long merchantId, List<CartItem> items,
                                                  CreateOrderReq req, BigDecimal allocatedDiscount,
                                                  MarketingService.Promotion promotion) {
        BigDecimal subtotal = BigDecimal.ZERO;
        for (CartItem item : items) {
            subtotal = subtotal.add(item.getPrice().multiply(BigDecimal.valueOf(item.getQuantity())));
            deductStock(item.getSkuId(), item.getQuantity());
        }
        // R-03：子单优惠由整单优惠分摊而来，不再按子单独立重算，保证展示与实付一致
        BigDecimal total = subtotal.subtract(allocatedDiscount == null ? BigDecimal.ZERO : allocatedDiscount);
        if (total.compareTo(BigDecimal.ZERO) < 0) {
            total = BigDecimal.ZERO;
        }

        Order order = new Order();
        order.setOrderNo(nextOrderNo(userId));
        order.setUserId(userId);
        order.setMerchantId(merchantId);
        order.setTotalAmount(total);
        order.setStatus(OrderStatus.PENDING_PAYMENT.name());
        order.setReceiverName(req.receiverName());
        order.setReceiverPhone(req.receiverPhone());
        order.setReceiverAddress(req.receiverAddress());
        orderMapper.insert(order);
        if (marketingService != null && promotion != null && promotion.discount().compareTo(BigDecimal.ZERO) > 0) {
            marketingService.saveOrderPromotion(order.getId(), promotion);
            marketingService.consume(promotion, userId, order.getId());
        }

        for (CartItem item : items) {
            OrderItem oi = new OrderItem();
            oi.setOrderId(order.getId());
            oi.setProductId(item.getProductId());
            oi.setSkuId(item.getSkuId());
            oi.setProductName(item.getProductName());
            oi.setSizeLabel(item.getSizeLabel());
            oi.setPrice(item.getPrice());
            oi.setQuantity(item.getQuantity());
            oi.setImageUrl(item.getImageUrl());
            orderMapper.insertItem(oi);
            productMapper.addSales(item.getProductId(), item.getQuantity());
        }

        log.info("order_created orderNo={} userId={} merchantId={} amount={}",
                order.getOrderNo(), userId, merchantId, total);
        return detail(userId, order.getId());
    }

    /**
     * 乐观锁扣减库存：读取 version → CAS 更新 → 失败重试（最多 3 次）。
     */
    private void deductStock(Long skuId, int quantity) {
        for (int attempt = 1; attempt <= MAX_RETRY; attempt++) {
            ProductSku sku = skuMapper.findById(skuId);
            if (sku == null) {
                throw BizException.notFound("尺码不存在");
            }
            if (sku.getEnabled() != null && sku.getEnabled() == 0) {
                throw new BizException("尺码「" + sku.getSizeLabel() + "」已停用，请重新选择");
            }
            if (sku.getStock() < quantity) {
                throw BizException.conflict("库存不足，仅剩 " + sku.getStock() + " 件");
            }
            int rows = skuMapper.deductStock(skuId, sku.getVersion(), quantity);
            if (rows == 1) {
                return;
            }
            log.warn("stock_cas_retry skuId={} attempt={}", skuId, attempt);
        }
        throw BizException.conflict("当前下单人数较多，库存更新失败，请稍后重试");
    }

    /* ---------------- 状态流转 ---------------- */

    @Transactional
    public Map<String, Object> pay(Long userId, Long orderId) {
        Order order = requireOwnedOrder(userId, orderId);
        if (!OrderStatus.of(order.getStatus()).canTransitionTo(OrderStatus.PAID)) {
            throw BizException.conflict("当前状态（" + label(order.getStatus()) + "）不可支付");
        }
        if (orderMapper.markPaid(orderId) == 0) {
            throw BizException.conflict("订单状态已变化，请刷新后重试");
        }
        notifyPaid(order);
        return detail(userId, orderId);
    }

    /** 支付成功通知（FR-11：ORDER_PAID） */
    private void notifyPaid(Order order) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("orderNo", order.getOrderNo());
        params.put("orderId", String.valueOf(order.getId()));
        notificationService.notify(order.getUserId(), NotificationEvent.ORDER_PAID, params, order.getId());
    }

    @Transactional
    public Map<String, Object> cancel(Long userId, Long orderId, String reason) {
        Order order = requireOwnedOrder(userId, orderId);
        if (!OrderStatus.of(order.getStatus()).canTransitionTo(OrderStatus.CANCELLED)) {
            throw BizException.conflict("当前状态（" + label(order.getStatus()) + "）不可取消");
        }
        String cancelReason = reason == null || reason.isBlank() ? "用户取消" : reason;
        if (orderMapper.markCancelled(orderId, cancelReason) == 0) {
            throw BizException.conflict("订单状态已变化，请刷新后重试");
        }
        restoreStockForOrder(orderId);
        notifyCancelled(order, cancelReason);
        return detail(userId, orderId);
    }

    /**
     * 超时未支付自动取消（FR-4）：复用用户取消的状态机与库存回补逻辑。
     * 状态条件更新保证只有真正抢到 PENDING_PAYMENT → CANCELLED 的实例才回补，重复扫描不会补两次。
     */
    @Transactional
    public int cancelTimeoutOrders(int minutes, int limit) {
        int timeout = Math.max(1, Math.min(minutes, 60 * 24 * 30));
        int size = Math.max(1, Math.min(limit, 100));
        List<Order> orders = orderMapper.findTimeoutPendingPayment(timeout, size);
        int cancelled = 0;
        for (Order order : orders) {
            String reason = "超时未支付自动取消";
            if (orderMapper.markCancelled(order.getId(), reason) == 0) {
                continue;
            }
            restoreStockForOrder(order.getId());
            notifyCancelled(order, reason);
            cancelled++;
            log.info("order_timeout_cancelled orderNo={} userId={} timeoutMinutes={}",
                    order.getOrderNo(), order.getUserId(), timeout);
        }
        return cancelled;
    }

    /** 取消后的库存回补（用户取消 / 超时取消共用）：系统回补不触发商家补货到货提醒（R-13） */
    private void restoreStockForOrder(Long orderId) {
        for (OrderItem item : orderMapper.findItems(orderId)) {
            ProductSku sku = skuMapper.findById(item.getSkuId());
            int before = sku == null || sku.getStock() == null ? 0 : sku.getStock();
            skuMapper.restoreStock(item.getSkuId(), item.getQuantity());
            restockAlertService.onStockIncreased(item.getSkuId(), before, before + item.getQuantity(),
                    RestockAlertService.Source.ORDER_RESTORE);
        }
    }

    /** 订单取消通知（FR-11：ORDER_CANCELLED） */
    private void notifyCancelled(Order order, String reason) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("orderNo", order.getOrderNo());
        params.put("orderId", String.valueOf(order.getId()));
        params.put("reason", reason == null || reason.isBlank() ? "" : "（" + reason + "）");
        notificationService.notify(order.getUserId(), NotificationEvent.ORDER_CANCELLED, params, order.getId());
    }

    /**
     * 商家发货：必须填写快递公司与快递单号（买家侧可见物流），缺失返回 40000。
     */
    @Transactional
    public Map<String, Object> ship(Long merchantUserId, Long orderId, String expressCompany, String trackingNo) {
        if (expressCompany == null || expressCompany.isBlank()) {
            throw new BizException("请填写快递公司");
        }
        if (trackingNo == null || trackingNo.isBlank()) {
            throw new BizException("请填写快递单号");
        }
        if (expressCompany.trim().length() > 60 || trackingNo.trim().length() > 60) {
            throw new BizException("快递公司/单号不超过 60 个字符");
        }
        Merchant merchant = merchantService.requireMerchant(merchantUserId);
        Order order = orderMapper.findById(orderId);
        if (order == null) {
            throw BizException.notFound("订单不存在");
        }
        if (!merchant.getId().equals(order.getMerchantId())) {
            throw BizException.forbidden("无权操作其他商家的订单");
        }
        // 已付款 → 待发货 由支付回调任务推进，这里兼容直接发货
        if (OrderStatus.of(order.getStatus()) == OrderStatus.PAID) {
            orderMapper.markPendingShipment(orderId);
        }
        if (orderMapper.markShipped(orderId, expressCompany.trim(), trackingNo.trim()) == 0) {
            throw BizException.conflict("仅待发货订单可以发货");
        }
        notifyShipped(order, expressCompany.trim(), trackingNo.trim());
        return detailForMerchant(orderId);
    }

    /** 发货通知（FR-11：ORDER_SHIPPED） */
    private void notifyShipped(Order order, String company, String trackingNo) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("orderNo", order.getOrderNo());
        params.put("orderId", String.valueOf(order.getId()));
        params.put("company", company);
        params.put("trackingNo", trackingNo);
        notificationService.notify(order.getUserId(), NotificationEvent.ORDER_SHIPPED, params, order.getId());
    }

    /**
     * 买家确认收货：状态机 SHIPPED → COMPLETED（单向，只会成功一次），随后把订单明细写入衣橱。
     */
    @Transactional
    public Map<String, Object> confirm(Long userId, Long orderId) {
        requireOwnedOrder(userId, orderId);
        if (orderMapper.markCompleted(orderId) == 0) {
            throw BizException.conflict("仅待收货订单可以确认收货");
        }
        importOrderItemsToWardrobe(orderId);
        notifyCompleted(orderId);
        return detail(userId, orderId);
    }

    /** 完成通知（FR-11：ORDER_COMPLETED，跳转商品详情写评价） */
    private void notifyCompleted(Long orderId) {
        Order order = orderMapper.findById(orderId);
        if (order == null) {
            return;
        }
        List<OrderItem> items = orderMapper.findItems(orderId);
        Long productId = items.isEmpty() ? null : items.get(0).getProductId();
        Map<String, String> params = new LinkedHashMap<>();
        params.put("orderNo", order.getOrderNo());
        params.put("orderId", String.valueOf(order.getId()));
        params.put("productId", productId == null ? "" : String.valueOf(productId));
        notificationService.notify(order.getUserId(), NotificationEvent.ORDER_COMPLETED, params, order.getId());
    }

    /**
     * 确认收货即入库：把 order_item 逐条写成 wardrobe_item（source=ORDER，带 order_id / order_item_id）。
     * <p>
     * 幂等策略：状态机保证 confirm 不会二次成功 + order_item_id 查重兜底，不建唯一键
     * （用户可能同时手动录入同名同色衣物，唯一键会误伤）。
     */
    private void importOrderItemsToWardrobe(Long orderId) {
        Order order = orderMapper.findById(orderId);
        if (order == null) {
            return;
        }
        String ownerId = String.valueOf(order.getUserId());
        List<OrderItem> items = orderMapper.findItems(orderId);
        if (items.isEmpty()) {
            return;
        }
        // 批量装配：一次查商品、一次查已入库明细，消除循环内单查（N+1）
        List<Long> productIds = items.stream().map(OrderItem::getProductId)
                .filter(java.util.Objects::nonNull).distinct().toList();
        Map<Long, Product> productMap = new HashMap<>();
        if (!productIds.isEmpty()) {
            for (Product product : productMapper.findByIds(productIds)) {
                productMap.put(product.getId(), product);
            }
        }
        Set<Long> alreadyImported = new HashSet<>();
        List<Long> orderItemIds = items.stream().map(OrderItem::getId).toList();
        for (Long importedId : wardrobeItemMapper.findImportedOrderItemIds(orderItemIds)) {
            alreadyImported.add(importedId);
        }
        for (OrderItem oi : items) {
            if (alreadyImported.contains(oi.getId())) {
                continue;
            }
            Product product = productMap.get(oi.getProductId());
            WardrobeItem item = new WardrobeItem();
            item.setOwnerType(UserContext.OWNER_USER);
            item.setOwnerId(ownerId);
            item.setProductId(oi.getProductId());
            item.setRoomId(null);
            item.setOrderId(orderId);
            item.setOrderItemId(oi.getId());
            item.setName(product == null ? oi.getProductName() : product.getName());
            item.setCategory(product == null ? Category.ACCESSORY.getCode() : product.getCategory());
            item.setColorCode(product == null ? "gray" : product.getColorCode());
            item.setSeason(product == null || product.getSeason() == null ? "ALL" : product.getSeason());
            item.setThickness("MEDIUM");
            item.setOccasion("CASUAL");
            item.setImageUrl(oi.getImageUrl() != null ? oi.getImageUrl()
                    : (product == null ? null : product.getCoverUrl()));
            item.setSizeLabel(oi.getSizeLabel());
            item.setSource(WardrobeItem.SOURCE_ORDER);
            item.setStatus(WardrobeItem.STATUS_ACTIVE);
            wardrobeItemMapper.insert(item);
            log.info("wardrobe_import orderId={} orderItemId={} userId={} itemId={}",
                    orderId, oi.getId(), order.getUserId(), item.getId());
        }
    }

    /** 模拟支付回调：把"已付款"推进到"待发货" */
    @Transactional
    public int advancePaidOrders(int seconds) {
        List<Order> orders = orderMapper.findPaidToAdvance(seconds);
        int advanced = 0;
        for (Order order : orders) {
            if (orderMapper.markPendingShipment(order.getId()) == 1) {
                advanced++;
            }
        }
        return advanced;
    }

    /* ---------------- 查询 ---------------- */

    public Map<String, Object> detail(Long userId, Long orderId) {
        Order order = requireOwnedOrder(userId, orderId);
        return view(order);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> detailForMerchant(Long orderId) {
        Order order = orderMapper.findById(orderId);
        if (order == null) {
            throw BizException.notFound("订单不存在");
        }
        return view(order);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listByUser(Long userId, int page, int size) {
        int p = PageParams.page(page);
        int s = Math.min(Math.max(size, 1), 50);
        return orderMapper.listByUser(userId, s, PageParams.offset(p, s)).stream().map(this::view).toList();
    }

    @Transactional(readOnly = true)
    public Map<String, Object> listByMerchant(Long merchantUserId, String status, int page, int size) {
        Merchant merchant = merchantService.requireMerchant(merchantUserId);
        int p = PageParams.page(page);
        int s = Math.min(Math.max(size, 1), 50);
        List<Map<String, Object>> list = orderMapper.listByMerchant(merchant.getId(), status, s, PageParams.offset(p, s))
                .stream().map(this::view).toList();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("list", list);
        data.put("total", orderMapper.countByMerchant(merchant.getId(), status));
        data.put("page", p);
        data.put("size", s);
        return data;
    }

    private Order requireOwnedOrder(Long userId, Long orderId) {
        Order order = orderMapper.findById(orderId);
        if (order == null) {
            throw BizException.notFound("订单不存在");
        }
        if (!order.getUserId().equals(userId)) {
            throw BizException.forbidden("无权查看该订单");
        }
        return order;
    }

    private Map<String, Object> view(Order order) {
        List<OrderItem> items = orderMapper.findItems(order.getId());
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", order.getId());
        view.put("orderNo", order.getOrderNo());
        view.put("totalAmount", order.getTotalAmount());
        view.put("status", order.getStatus());
        view.put("statusText", label(order.getStatus()));
        view.put("refundStatus", order.getRefundStatus());
        view.put("receiverName", order.getReceiverName());
        view.put("receiverPhone", order.getReceiverPhone());
        view.put("receiverAddress", order.getReceiverAddress());
        view.put("expressCompany", order.getExpressCompany());
        view.put("trackingNo", order.getTrackingNo());
        view.put("createdAt", order.getCreatedAt());
        view.put("paidAt", order.getPaidAt());
        view.put("shippedAt", order.getShippedAt());
        view.put("deliveredAt", order.getDeliveredAt());
        view.put("completedAt", order.getCompletedAt());
        view.put("cancelReason", order.getCancelReason());
        view.put("items", items);
        view.put("itemCount", items.stream().mapToInt(OrderItem::getQuantity).sum());
        view.put("timeline", timeline(order));
        return view;
    }

    /**
     * 物流全链路时间线（P1-4）：节点时间全部取本地状态时间，不接任何外部物流 API。
     * 未达成的节点 time 为空、done=false，前端灰显。
     */
    private List<Map<String, Object>> timeline(Order order) {
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("MM-dd HH:mm");
        String express = (order.getExpressCompany() == null ? "" : order.getExpressCompany())
                + (order.getTrackingNo() == null ? "" : " " + order.getTrackingNo());
        List<Map<String, Object>> nodes = new ArrayList<>();
        nodes.add(timelineNode("已下单", order.getCreatedAt(), true, "", fmt));
        nodes.add(timelineNode("已付款", order.getPaidAt(), order.getPaidAt() != null, "", fmt));
        nodes.add(timelineNode("商家已发货", order.getShippedAt(), order.getShippedAt() != null, express.trim(), fmt));
        nodes.add(timelineNode("运输中/派送", order.getDeliveredAt(), order.getDeliveredAt() != null,
                order.getDeliveredAt() == null ? "预计送达（模拟）" : "", fmt));
        nodes.add(timelineNode("已完成", order.getCompletedAt(), order.getCompletedAt() != null, "", fmt));
        return nodes;
    }

    private Map<String, Object> timelineNode(String label, LocalDateTime time, boolean done,
                                             String desc, DateTimeFormatter fmt) {
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("label", label);
        node.put("time", time == null ? "" : time.format(fmt));
        node.put("done", done);
        node.put("desc", desc == null ? "" : desc);
        return node;
    }

    private String label(String status) {
        try {
            return OrderStatus.of(status).getLabel();
        } catch (Exception ex) {
            return status;
        }
    }

    /** 秒级时间戳 + userId 后三位 + 进程内自增序列，拆单同秒也不会碰撞（R-12） */
    private String nextOrderNo(Long userId) {
        String ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
        long seq = ORDER_SEQ.incrementAndGet();
        return ts + String.format("%03d", userId % 1000) + String.format("%04d", seq);
    }
}

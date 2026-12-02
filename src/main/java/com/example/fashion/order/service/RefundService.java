package com.example.fashion.order.service;

import com.example.fashion.common.BizException;
import com.example.fashion.common.SecurityAuditService;
import com.example.fashion.common.UserContext;
import com.example.fashion.merchant.domain.Merchant;
import com.example.fashion.merchant.service.MerchantService;
import com.example.fashion.notification.domain.NotificationEvent;
import com.example.fashion.notification.service.NotificationService;
import com.example.fashion.notification.service.RestockAlertService;
import com.example.fashion.order.domain.Order;
import com.example.fashion.order.domain.OrderItem;
import com.example.fashion.order.domain.OrderStatus;
import com.example.fashion.order.domain.RefundRequest;
import com.example.fashion.order.repository.OrderMapper;
import com.example.fashion.order.repository.RefundMapper;
import com.example.fashion.product.domain.Product;
import com.example.fashion.product.domain.ProductSku;
import com.example.fashion.product.repository.ProductMapper;
import com.example.fashion.product.repository.ProductSkuMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * 退款 / 售后闭环（P0-3 / 设计 04 第一部分）。
 * <p>
 * - 买家提交（仅退款 / 退货退款）→ 商家审核 → 状态回写 → 库存回补 → 通知；
 * - 金额一律后端按 order_item.price × quantity 计算，不信任前端传值；
 * - 库存回补只在退款 COMPLETED 时发生一次；退货回补不触发商家补货的到货提醒（R-13）；
 * - 一订单同时只允许一笔进行中退款（PENDING/APPROVED），前置校验 + 状态 UPDATE 防重；
 * - 退款前状态落库到 prev_status，用于拒绝/部分退款完成后原样恢复（R-01/R-06）。
 */
@Service
    public class RefundService {

    private static final Logger log = LoggerFactory.getLogger(RefundService.class);

    private final RefundMapper refundMapper;
    private final OrderMapper orderMapper;
    private final ProductMapper productMapper;
    private final ProductSkuMapper skuMapper;
    private final MerchantService merchantService;
    private final NotificationService notificationService;
    private final RestockAlertService restockAlertService;
    /** 安全审计日志（退款等敏感操作） */
    private final SecurityAuditService securityAuditService;

    public RefundService(RefundMapper refundMapper, OrderMapper orderMapper, ProductMapper productMapper,
                         ProductSkuMapper skuMapper, MerchantService merchantService,
                         NotificationService notificationService, RestockAlertService restockAlertService,
                         SecurityAuditService securityAuditService) {
        this.refundMapper = refundMapper;
        this.orderMapper = orderMapper;
        this.productMapper = productMapper;
        this.skuMapper = skuMapper;
        this.merchantService = merchantService;
        this.notificationService = notificationService;
        this.restockAlertService = restockAlertService;
        this.securityAuditService = securityAuditService;
    }

    /** 退款申请入参：金额由后端计算，前端只传类型/原因/明细/凭证 */
    public record RefundApplyReq(@NotNull @Positive Long orderId,
                                 @Positive Long orderItemId,
                                 @NotBlank @Pattern(regexp = "^(ONLY_REFUND|RETURN_REFUND)$",
                                         message = "退款类型只能是 ONLY_REFUND 或 RETURN_REFUND") String type,
                                 @NotBlank @Size(min = 2, max = 200) String reason,
                                 @Size(max = 6) List<@Size(max = 255) String> evidence) {
    }

    /* ---------------- 买家侧 ---------------- */

    @Transactional
    public Map<String, Object> apply(Long userId, RefundApplyReq req) {
        if (req == null || req.orderId() == null) {
            throw new BizException("请选择要退款的订单");
        }
        String type = req.type();
        if (!RefundRequest.TYPE_ONLY_REFUND.equals(type) && !RefundRequest.TYPE_RETURN_REFUND.equals(type)) {
            throw new BizException("退款类型只能是 ONLY_REFUND 或 RETURN_REFUND");
        }
        if (req.reason() == null || req.reason().isBlank()) {
            throw new BizException("请填写退款原因");
        }
        String reason = req.reason().trim();
        if (reason.length() > 200) {
            throw new BizException("退款原因不超过 200 字");
        }

        Order order = orderMapper.findById(req.orderId());
        if (order == null) {
            throw BizException.notFound("订单不存在");
        }
        if (!order.getUserId().equals(userId)) {
            throw BizException.forbidden("无权对该订单申请退款");
        }
        // 可申请退款的状态：已付款、待发货、待收货、已完成（排除取消/已退款）
        OrderStatus status = OrderStatus.of(order.getStatus());
        if (status != OrderStatus.PAID && status != OrderStatus.PENDING_SHIPMENT
                && status != OrderStatus.SHIPPED && status != OrderStatus.COMPLETED) {
            throw BizException.conflict("当前订单状态（" + status.getLabel() + "）不可申请退款");
        }
        // 一订单同时只有一笔进行中退款
        if (refundMapper.findActiveByOrder(order.getId()) != null) {
            throw BizException.conflict("该订单已有进行中的退款申请");
        }

        // 金额后端计算：整单退款取订单总额，指定明细则取该明细 price × quantity
        BigDecimal amount;
        Long orderItemId = req.orderItemId();
        if (orderItemId != null) {
            OrderItem item = orderMapper.findItemById(orderItemId);
            if (item == null || !order.getId().equals(item.getOrderId())) {
                throw new BizException("退款明细不属于该订单");
            }
            // R-06：同一明细已有进行中或已完成的退款则不可重复退；REJECTED 已释放可重试
            if (refundMapper.countActiveByOrderItem(orderItemId) > 0) {
                throw BizException.conflict("该明细已有退款申请，请勿重复提交");
            }
            amount = item.getPrice().multiply(BigDecimal.valueOf(item.getQuantity()));
        } else {
            // R-06 回归修复：整单退款只能退「尚未退过的部分」。已有部分退款完成时，
            // 必须从订单总额中扣减已 REFUND_COMPLETED 的金额，否则会对已退明细二次退款。
            BigDecimal alreadyRefunded = refundMapper.sumCompletedRefundAmount(order.getId());
            if (alreadyRefunded == null) {
                // 核定不了已退金额时fail-closed，绝不放行整单全额退款
                throw BizException.conflict("无法核定已退款金额，请按订单明细逐笔申请退款");
            }
            BigDecimal remaining = order.getTotalAmount().subtract(alreadyRefunded);
            if (remaining.compareTo(BigDecimal.ZERO) <= 0) {
                throw BizException.conflict("该订单已全额退款，无法再次申请");
            }
            amount = remaining;
        }
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BizException("退款金额异常，无法申请");
        }

        // R-05：先做订单状态 CAS，抢不到锁就直接失败，避免无谓落库与后续的库存误回补
        if (orderMapper.markRefunding(order.getId(), RefundRequest.STATUS_PENDING) == 0) {
            throw BizException.conflict("订单状态已变化，请刷新后重试");
        }

        String evidence = validateEvidence(req.evidence());
        RefundRequest refund = new RefundRequest();
        refund.setRefundNo(nextRefundNo(userId));
        refund.setOrderId(order.getId());
        refund.setOrderItemId(orderItemId);
        refund.setUserId(userId);
        refund.setMerchantId(order.getMerchantId());
        refund.setType(type);
        refund.setAmount(amount);
        refund.setReason(reason);
        refund.setEvidence(evidence);
        refund.setStatus(RefundRequest.STATUS_PENDING);
        // R-01/R-06：落库时记住真实退款前状态，供拒绝与部分退款完成后原样恢复
        refund.setPrevStatus(order.getStatus());
        refundMapper.insert(refund);

        // 通知商家：新的退款申请
        Map<String, String> params = new LinkedHashMap<>();
        params.put("orderNo", order.getOrderNo());
        params.put("orderId", String.valueOf(order.getId()));
        if (order.getMerchantId() != null) {
            for (Long mid : orderMapper.findMerchantUserIds(order.getMerchantId())) {
                notificationService.notify(mid, NotificationEvent.REFUND_APPLIED, params, refund.getId());
            }
        }
        log.info("refund_applied refundNo={} orderId={} userId={} amount={} type={}",
                refund.getRefundNo(), order.getId(), userId, amount, type);
        return view(refund, order);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listMine(Long userId) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (RefundRequest r : refundMapper.listByUser(userId)) {
            Order order = orderMapper.findById(r.getOrderId());
            result.add(view(r, order));
        }
        return result;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> detail(Long userId, Long refundId, boolean merchantSide) {
        RefundRequest r = requireRefund(refundId);
        Order order = orderMapper.findById(r.getOrderId());
        if (merchantSide) {
            Merchant merchant = merchantService.requireMerchant(userId);
            if (!merchant.getId().equals(r.getMerchantId())) {
                throw BizException.forbidden("无权查看其他商家的退款");
            }
        } else if (!r.getUserId().equals(userId)) {
            throw BizException.forbidden("无权查看该退款申请");
        }
        return view(r, order);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listByMerchant(Long userId, String status) {
        Merchant merchant = merchantService.requireMerchant(userId);
        String st = (status == null || status.isBlank()) ? null : status.trim().toUpperCase();
        List<Map<String, Object>> result = new ArrayList<>();
        for (RefundRequest r : refundMapper.listByMerchant(merchant.getId(), st)) {
            Order order = orderMapper.findById(r.getOrderId());
            result.add(view(r, order));
        }
        return result;
    }

    /* ---------------- 商家审核 ---------------- */

    /** 商家同意：仅退款直接完成（回补库存），退货退款进入 APPROVED 等买家回填物流 */
    @Transactional
    public Map<String, Object> approve(Long merchantUserId, Long refundId, String returnAddr) {
        RefundRequest r = requireRefund(refundId);
        requireMerchantOwner(merchantUserId, r);
        boolean returnRefund = RefundRequest.TYPE_RETURN_REFUND.equals(r.getType());
        if (returnRefund && (returnAddr == null || returnAddr.isBlank())) {
            throw new BizException("退货退款请填写退货地址");
        }
        String targetStatus = returnRefund ? RefundRequest.STATUS_APPROVED : RefundRequest.STATUS_COMPLETED;
        if (refundMapper.approve(refundId, targetStatus, returnAddr == null ? null : returnAddr.trim()) == 0) {
            throw BizException.conflict("该退款申请已处理，请刷新后重试");
        }
        Order order = orderMapper.findById(r.getOrderId());
        if (returnRefund) {
            if (orderMapper.updateRefundStatus(order.getId(), RefundRequest.STATUS_APPROVED) == 0) {
                throw BizException.conflict("订单状态已变化，退款审核未完成");
            }
            notifyBuyer(r, NotificationEvent.REFUND_APPROVED, order, null);
        } else {
            // 仅退款：完成退款 → 订单置 REFUNDED → 回补库存一次
            finishRefund(r, order);
        }
        log.info("refund_approved refundNo={} type={} target={}", r.getRefundNo(), r.getType(), targetStatus);
        securityAuditService.log("refund_approved",
                "refundId", refundId, "orderId", r.getOrderId(), "merchantUserId", merchantUserId,
                "type", r.getType(), "target", targetStatus);
        return view(refundMapper.findById(refundId), orderMapper.findById(r.getOrderId()));
    }

    /** 商家拒绝：订单状态回滚到原状态，用户可再次申请 */
    @Transactional
    public Map<String, Object> reject(Long merchantUserId, Long refundId, String reason) {
        RefundRequest r = requireRefund(refundId);
        requireMerchantOwner(merchantUserId, r);
        if (reason == null || reason.isBlank()) {
            throw new BizException("拒绝退款请填写原因");
        }
        if (refundMapper.reject(refundId, reason.trim()) == 0) {
            throw BizException.conflict("该退款申请已处理，请刷新后重试");
        }
        Order order = orderMapper.findById(r.getOrderId());
        // R-01：恢复到申请退款那一刻的真实状态，而不是硬编码 PAID
        OrderStatus restore = resolvePrevStatus(r, order);
        if (orderMapper.restoreFromRefunding(order.getId(), restore.name()) == 0) {
            throw BizException.conflict("订单状态已变化，退款回滚未完成");
        }
        Map<String, String> params = new LinkedHashMap<>();
        params.put("orderNo", order.getOrderNo());
        params.put("reason", reason.trim());
        notificationService.notify(r.getUserId(), NotificationEvent.REFUND_REJECTED, params, r.getId());
        log.info("refund_rejected refundNo={} reason={} restore={}", r.getRefundNo(), reason.trim(), restore);
        securityAuditService.log("refund_rejected",
                "refundId", refundId, "orderId", r.getOrderId(), "merchantUserId", merchantUserId);
        return view(refundMapper.findById(refundId), orderMapper.findById(r.getOrderId()));
    }

    /** 买家回填退货物流 */
    @Transactional
    public Map<String, Object> fillReturnShipping(Long userId, Long refundId, String company, String tracking) {
        RefundRequest r = requireRefund(refundId);
        if (!r.getUserId().equals(userId)) {
            throw BizException.forbidden("无权操作该退款申请");
        }
        if (company == null || company.isBlank() || tracking == null || tracking.isBlank()) {
            throw new BizException("请填写退货快递公司与单号");
        }
        if (refundMapper.fillReturnShipping(refundId, company.trim(), tracking.trim()) == 0) {
            throw BizException.conflict("当前退款状态不可回填退货物流");
        }
        return view(refundMapper.findById(refundId), orderMapper.findById(r.getOrderId()));
    }

    /** 商家确认收货 → 退货退款完成，回补库存一次 */
    @Transactional
    public Map<String, Object> confirmReturn(Long merchantUserId, Long refundId) {
        RefundRequest r = requireRefund(refundId);
        requireMerchantOwner(merchantUserId, r);
        if (refundMapper.completeReturn(refundId) == 0) {
            throw BizException.conflict("买家尚未回填退货物流，或该退款已处理");
        }
        Order order = orderMapper.findById(r.getOrderId());
        finishRefund(r, order);
        log.info("refund_return_completed refundNo={}", r.getRefundNo());
        return view(refundMapper.findById(refundId), orderMapper.findById(r.getOrderId()));
    }

    /* ---------------- 内部工具 ---------------- */

    /**
     * 退款完成：整单退款置 REFUNDED 终态；部分退款恢复到退款前状态，订单仍可继续操作。
     * 状态 CAS 成功之后才回补库存，CAS 失败由事务整体回滚。
     */
    private void finishRefund(RefundRequest r, Order order) {
        if (r.getOrderItemId() == null) {
            if (orderMapper.markRefunded(order.getId()) == 0) {
                throw BizException.conflict("订单状态已变化，退款完成失败");
            }
        } else {
            // R-06：部分退款不终结整单，回到 prevStatus 后可继续退其它明细
            OrderStatus restore = resolvePrevStatus(r, order);
            if (orderMapper.restoreFromRefunding(order.getId(), restore.name()) == 0) {
                throw BizException.conflict("订单状态已变化，部分退款完成失败");
            }
        }
        // 库存回补：整单退所有明细、部分退只退指定明细
        if (r.getOrderItemId() != null) {
            OrderItem item = orderMapper.findItemById(r.getOrderItemId());
            if (item != null) {
                restoreStock(item.getSkuId(), item.getQuantity());
            }
        } else {
            // R-06 回归修复：已成功退款过的明细不再回补库存，避免同一 SKU 二次入库
            Set<Long> refundedItemIds = new HashSet<>(
                    refundMapper.findCompletedRefundItemIds(order.getId()));
            for (OrderItem item : orderMapper.findItems(order.getId())) {
                if (refundedItemIds.contains(item.getId())) {
                    continue;
                }
                restoreStock(item.getSkuId(), item.getQuantity());
            }
        }
        Map<String, String> params = new LinkedHashMap<>();
        params.put("orderNo", order.getOrderNo());
        params.put("amount", r.getAmount().toPlainString());
        notificationService.notify(r.getUserId(), NotificationEvent.REFUND_SUCCEEDED, params, r.getId());
    }

    /** 回补库存：系统回滚引发的补货不触发商家补货到货提醒（R-13） */
    private void restoreStock(Long skuId, int quantity) {
        ProductSku sku = skuMapper.findById(skuId);
        int before = sku == null || sku.getStock() == null ? 0 : sku.getStock();
        skuMapper.restoreStock(skuId, quantity);
        restockAlertService.onStockIncreased(skuId, before, before + quantity,
                RestockAlertService.Source.ORDER_RESTORE);
    }

    /**
     * 取退款前订单状态。
     * <p>新退款单直接用落库时的 prev_status；历史退款单没有该字段时，按订单时间线兜底推断，
     * 避免还原成「退款中」或硬编码 PAID 造成状态倒退。
     */
    private OrderStatus resolvePrevStatus(RefundRequest r, Order order) {
        String prev = r.getPrevStatus();
        if (prev != null && !prev.isBlank()) {
            try {
                OrderStatus parsed = OrderStatus.of(prev);
                // 白名单：只有这四种状态可能是真实的「退款前状态」。
                // REFUNDING/CANCELLED/REFUNDED 是历史脏数据，原样恢复会把订单永久卡在 REFUNDING。
                if (parsed == OrderStatus.PAID || parsed == OrderStatus.PENDING_SHIPMENT
                        || parsed == OrderStatus.SHIPPED || parsed == OrderStatus.COMPLETED) {
                    return parsed;
                }
            } catch (IllegalArgumentException ignored) {
                // 非法状态字符串：走下面的时间线推断
            }
        }
        if (order.getCompletedAt() != null) {
            return OrderStatus.COMPLETED;
        }
        if (order.getShippedAt() != null) {
            return OrderStatus.SHIPPED;
        }
        return OrderStatus.PAID;
    }

    private void requireMerchantOwner(Long merchantUserId, RefundRequest r) {
        Merchant merchant = merchantService.requireMerchant(merchantUserId);
        if (!merchant.getId().equals(r.getMerchantId())) {
            throw BizException.forbidden("无权处理其他商家的退款");
        }
    }

    private RefundRequest requireRefund(Long refundId) {
        RefundRequest r = refundMapper.findById(refundId);
        if (r == null) {
            throw BizException.notFound("退款申请不存在");
        }
        return r;
    }

    private void notifyBuyer(RefundRequest r, NotificationEvent event, Order order, String extra) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("orderNo", order.getOrderNo());
        params.put("orderId", String.valueOf(order.getId()));
        params.put("reason", extra == null ? "" : extra);
        notificationService.notify(r.getUserId(), event, params, r.getId());
    }

    /** 凭证图片：JSON 数组字符串，最多 6 个相对路径 */
    private String validateEvidence(List<String> evidence) {
        if (evidence == null || evidence.isEmpty()) {
            return null;
        }
        if (evidence.size() > 6) {
            throw new BizException("退款凭证最多 6 张");
        }
        List<String> clean = new ArrayList<>();
        for (String u : evidence) {
            if (u != null && !u.isBlank() && u.length() <= 500) {
                clean.add(u.trim());
            }
        }
        if (clean.isEmpty()) {
            return null;
        }
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(clean);
        } catch (Exception ex) {
            return null;
        }
    }

    private Map<String, Object> view(RefundRequest r, Order order) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", r.getId());
        data.put("refundNo", r.getRefundNo());
        data.put("orderId", r.getOrderId());
        data.put("orderNo", order == null ? r.getOrderNo() : order.getOrderNo());
        data.put("orderItemId", r.getOrderItemId());
        data.put("userId", r.getUserId());
        data.put("merchantId", r.getMerchantId());
        data.put("type", r.getType());
        data.put("amount", r.getAmount());
        data.put("reason", r.getReason());
        data.put("evidence", parseEvidence(r.getEvidence()));
        data.put("status", r.getStatus());
        data.put("rejectReason", r.getRejectReason());
        data.put("returnAddr", r.getReturnAddr());
        data.put("returnCompany", r.getReturnCompany());
        data.put("returnTracking", r.getReturnTracking());
        data.put("createdAt", r.getCreatedAt());
        data.put("auditedAt", r.getAuditedAt());
        return data;
    }

    private List<String> parseEvidence(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper().readValue(json,
                    new com.fasterxml.jackson.core.type.TypeReference<List<String>>() {
                    });
        } catch (Exception ex) {
            return List.of();
        }
    }

    private String nextRefundNo(Long userId) {
        String ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
        int rnd = ThreadLocalRandom.current().nextInt(1000, 9999);
        return "RF" + ts + String.format("%03d", userId % 1000) + rnd;
    }
}

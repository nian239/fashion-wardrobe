package com.example.fashion.order.service;

import com.example.fashion.common.BizException;
import com.example.fashion.common.ErrorCode;
import com.example.fashion.common.SecurityAuditService;
import com.example.fashion.merchant.domain.Merchant;
import com.example.fashion.merchant.service.MerchantService;
import com.example.fashion.notification.service.NotificationService;
import com.example.fashion.notification.service.RestockAlertService;
import com.example.fashion.order.domain.Order;
import com.example.fashion.order.domain.OrderStatus;
import com.example.fashion.order.domain.RefundRequest;
import com.example.fashion.order.repository.OrderMapper;
import com.example.fashion.order.repository.RefundMapper;
import com.example.fashion.product.repository.ProductMapper;
import com.example.fashion.product.repository.ProductSkuMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * R-01 / R-05 / R-06 回归：状态恢复、CAS 校验、部分退款防重复。
 * 纯 Mockito，不依赖数据库与 Spring 容器。
 */
class RefundServiceTest {

    private RefundMapper refundMapper;
    private OrderMapper orderMapper;
    private ProductSkuMapper skuMapper;
    private MerchantService merchantService;
    private NotificationService notificationService;
    private RefundService service;

    @BeforeEach
    void setUp() {
        refundMapper = mock(RefundMapper.class);
        orderMapper = mock(OrderMapper.class);
        skuMapper = mock(ProductSkuMapper.class);
        merchantService = mock(MerchantService.class);
        notificationService = mock(NotificationService.class);
        service = new RefundService(refundMapper, orderMapper, mock(ProductMapper.class),
                skuMapper, merchantService, notificationService,
                mock(RestockAlertService.class), mock(SecurityAuditService.class));
    }

    private Order order(String status) {
        Order o = new Order();
        o.setId(1L);
        o.setOrderNo("NO-1");
        o.setUserId(10L);
        o.setMerchantId(20L);
        o.setStatus(status);
        o.setTotalAmount(new BigDecimal("100.00"));
        return o;
    }

    private RefundRequest refund(String prevStatus, String type) {
        RefundRequest r = new RefundRequest();
        r.setId(5L);
        r.setOrderId(1L);
        r.setUserId(10L);
        r.setMerchantId(20L);
        r.setType(type);
        r.setAmount(new BigDecimal("40.00"));
        r.setPrevStatus(prevStatus);
        r.setStatus(RefundRequest.STATUS_PENDING);
        return r;
    }

    private OrderStatus resolve(RefundRequest r, Order o) throws Exception {
        Method m = RefundService.class.getDeclaredMethod("resolvePrevStatus", RefundRequest.class, Order.class);
        m.setAccessible(true);
        return (OrderStatus) m.invoke(service, r, o);
    }

    /* ---------------- R-01：prevStatus ---------------- */

    @Test
    @DisplayName("落库的 prev_status 优先于订单当前状态与时间戳兜底")
    void resolveUsesStoredPrevStatus() throws Exception {
        RefundRequest r = refund("SHIPPED", RefundRequest.TYPE_ONLY_REFUND);
        Order o = order(OrderStatus.REFUNDING.name());
        o.setCompletedAt(LocalDateTime.now()); // 故意让兜底逻辑指向 COMPLETED
        assertEquals(OrderStatus.SHIPPED, resolve(r, o), "必须原样恢复申请退款那一刻的真实状态");
    }

    @Test
    @DisplayName("历史退款单无 prev_status 时按订单时间线兜底，且不会返回 REFUNDING")
    void resolveFallsBackByTimeline() throws Exception {
        RefundRequest r = refund(null, RefundRequest.TYPE_ONLY_REFUND);
        Order o = order(OrderStatus.REFUNDING.name());

        assertEquals(OrderStatus.PAID, resolve(r, o));
        o.setShippedAt(LocalDateTime.now());
        assertEquals(OrderStatus.SHIPPED, resolve(r, o));
        o.setCompletedAt(LocalDateTime.now());
        assertEquals(OrderStatus.COMPLETED, resolve(r, o));
        assertNotEquals(OrderStatus.REFUNDING, resolve(r, o));
    }

    @Test
    @DisplayName("脏 prev_status=REFUNDING 不得被原样恢复（应回落时间线推断）")
    void resolveMustNotReturnRefundingForDirtyPrevStatus() throws Exception {
        RefundRequest r = refund(OrderStatus.REFUNDING.name(), RefundRequest.TYPE_ONLY_REFUND);
        Order o = order(OrderStatus.REFUNDING.name());
        o.setShippedAt(LocalDateTime.now());
        assertNotEquals(OrderStatus.REFUNDING, resolve(r, o),
                " resolvePrevStatus 必须把 prev_status 白名单限定为 PAID/PENDING_SHIPMENT/SHIPPED/COMPLETED");
    }

    /* ---------------- R-05：CAS 返回值校验 ---------------- */

    @Test
    @DisplayName("拒绝退款：CAS 失败必须抛 409，且恢复目标为 prev_status")
    void rejectChecksRestoreCas() {
        RefundRequest r = refund("SHIPPED", RefundRequest.TYPE_ONLY_REFUND);
        when(refundMapper.findById(5L)).thenReturn(r);
        when(refundMapper.reject(5L, "不通过")).thenReturn(1);
        Merchant m = mock(Merchant.class);
        when(m.getId()).thenReturn(20L);
        when(merchantService.requireMerchant(30L)).thenReturn(m);
        when(orderMapper.findById(1L)).thenReturn(order(OrderStatus.REFUNDING.name()));
        when(orderMapper.restoreFromRefunding(1L, "SHIPPED")).thenReturn(1);

        service.reject(30L, 5L, "不通过");

        verify(orderMapper).restoreFromRefunding(1L, "SHIPPED");
    }

    @Test
    @DisplayName("拒绝退款：订单状态 CAS 返回 0 时抛 409（触发事务回滚）")
    void rejectThrowsWhenRestoreCasFails() {
        RefundRequest r = refund("PAID", RefundRequest.TYPE_ONLY_REFUND);
        when(refundMapper.findById(5L)).thenReturn(r);
        when(refundMapper.reject(5L, "不通过")).thenReturn(1);
        Merchant m = mock(Merchant.class);
        when(m.getId()).thenReturn(20L);
        when(merchantService.requireMerchant(30L)).thenReturn(m);
        when(orderMapper.findById(1L)).thenReturn(order(OrderStatus.REFUNDING.name()));
        when(orderMapper.restoreFromRefunding(1L, "PAID")).thenReturn(0);

        BizException ex = assertThrows(BizException.class, () -> service.reject(30L, 5L, "不通过"));
        assertEquals(ErrorCode.CONFLICT, ex.getCode());
    }

    @Test
    @DisplayName("退货退款审核：订单退款子状态 CAS 返回 0 时抛 409")
    void approveReturnThrowsWhenSubStatusCasFails() {
        RefundRequest r = refund("PAID", RefundRequest.TYPE_RETURN_REFUND);
        when(refundMapper.findById(5L)).thenReturn(r);
        when(refundMapper.approve(5L, RefundRequest.STATUS_APPROVED, "退货地址")).thenReturn(1);
        Merchant m = mock(Merchant.class);
        when(m.getId()).thenReturn(20L);
        when(merchantService.requireMerchant(30L)).thenReturn(m);
        when(orderMapper.findById(1L)).thenReturn(order(OrderStatus.REFUNDING.name()));
        when(orderMapper.updateRefundStatus(1L, RefundRequest.STATUS_APPROVED)).thenReturn(0);

        BizException ex = assertThrows(BizException.class,
                () -> service.approve(30L, 5L, "退货地址"));
        assertEquals(ErrorCode.CONFLICT, ex.getCode());
    }

    @Test
    @DisplayName("申请退款：订单状态 CAS 失败时不得落库退款单")
    void applyDoesNotInsertWhenCasFails() {
        when(orderMapper.findById(1L)).thenReturn(order(OrderStatus.PAID.name()));
        when(refundMapper.findActiveByOrder(1L)).thenReturn(null);
        when(orderMapper.markRefunding(1L, RefundRequest.STATUS_PENDING)).thenReturn(0);

        BizException ex = assertThrows(BizException.class, () -> service.apply(10L,
                new RefundService.RefundApplyReq(1L, null, RefundRequest.TYPE_ONLY_REFUND, "不想要了", null)));
        assertEquals(ErrorCode.CONFLICT, ex.getCode());
        verify(refundMapper, never()).insert(any());
    }

    /* ---------------- R-06：部分退款完成后整单退款不得重复全额退 ---------------- */

    @Test
    @DisplayName("已部分退款完成后，整单退款金额必须扣除已退部分（强断言：100-40=60）")
    void fullRefundAfterPartialRefundRefundsOnlyRemainingAmount() {
        // Arrange：订单 100 元，其中 40 元明细已部分退款完成（订单已恢复 PAID）
        when(orderMapper.findById(1L)).thenReturn(order(OrderStatus.PAID.name()));
        when(refundMapper.findActiveByOrder(1L)).thenReturn(null);
        // 关键：必须 stub 新增的额度核定方法，否则 mock 默认返回 null 走 fail-closed 分支，属于弱验证
        when(refundMapper.sumCompletedRefundAmount(1L)).thenReturn(new BigDecimal("40.00"));
        when(orderMapper.markRefunding(1L, RefundRequest.STATUS_PENDING)).thenReturn(1);
        when(orderMapper.findMerchantUserIds(20L)).thenReturn(List.of());
        ArgumentCaptor<RefundRequest> captor = ArgumentCaptor.forClass(RefundRequest.class);

        // Act：买家申请整单退款
        service.apply(10L, new RefundService.RefundApplyReq(1L, null,
                RefundRequest.TYPE_ONLY_REFUND, "整单退款", null));

        // Assert：退款金额严格等于剩余可退 60.00，而非原始 100.00
        verify(refundMapper).insert(captor.capture());
        assertEquals(0, captor.getValue().getAmount().compareTo(new BigDecimal("60.00")),
                "整单退款金额应为订单总额 100 减去已退 40 = 60，实际 " + captor.getValue().getAmount());
    }

    @Test
    @DisplayName("整单退款完成时，已退过的明细不得二次回补库存（只回补未退的 B）")
    void fullRefundRestockSkipsAlreadyRefundedItems() {
        // Arrange：整单退款单（orderItemId=null）审核通过
        RefundRequest full = refund(null, RefundRequest.TYPE_ONLY_REFUND);
        full.setAmount(new BigDecimal("60.00"));
        full.setOrderItemId(null);
        when(refundMapper.findById(5L)).thenReturn(full);
        Merchant m = mock(Merchant.class);
        when(m.getId()).thenReturn(20L);
        when(merchantService.requireMerchant(30L)).thenReturn(m);
        when(refundMapper.approve(5L, RefundRequest.STATUS_COMPLETED, null)).thenReturn(1);
        when(orderMapper.findById(1L)).thenReturn(order(OrderStatus.REFUNDING.name()));
        when(orderMapper.markRefunded(1L)).thenReturn(1);
        // A 明细(id=100, sku=1001) 已退过；B 明细(id=101, sku=2001) 未退
        when(refundMapper.findCompletedRefundItemIds(1L)).thenReturn(List.of(100L));
        com.example.fashion.order.domain.OrderItem a = item(100L, 1001L);
        com.example.fashion.order.domain.OrderItem b = item(101L, 2001L);
        when(orderMapper.findItems(1L)).thenReturn(List.of(a, b));
        com.example.fashion.product.domain.ProductSku sku = new com.example.fashion.product.domain.ProductSku();
        sku.setId(2001L);
        sku.setStock(5);
        when(skuMapper.findById(2001L)).thenReturn(sku);
        when(skuMapper.restoreStock(2001L, 1)).thenReturn(1);

        // Act
        service.approve(30L, 5L, null);

        // Assert：只回补 B 的库存，A 不得二次回补
        verify(skuMapper).restoreStock(2001L, 1);
        verify(skuMapper, never()).restoreStock(1001L, 1);
    }

    private com.example.fashion.order.domain.OrderItem item(Long itemId, Long skuId) {
        com.example.fashion.order.domain.OrderItem oi = new com.example.fashion.order.domain.OrderItem();
        oi.setId(itemId);
        oi.setSkuId(skuId);
        oi.setQuantity(1);
        oi.setPrice(new BigDecimal("40.00"));
        return oi;
    }
}

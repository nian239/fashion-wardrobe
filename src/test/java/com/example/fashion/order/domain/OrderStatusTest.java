package com.example.fashion.order.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R-02：状态机枚举口径必须与 OrderMapper 的退款 SQL 一致。
 * 重点：COMPLETED 允许进入 REFUNDING；REFUNDING 不含 CANCELLED。
 */
class OrderStatusTest {

    @ParameterizedTest(name = "{0} 应允许发起退款（与 markRefunding SQL 的 IN 列表一致）")
    @EnumSource(value = OrderStatus.class, names = {"PAID", "PENDING_SHIPMENT", "SHIPPED", "COMPLETED"})
    @DisplayName("可退款状态 → REFUNDING")
    void refundableStatusesCanEnterRefunding(OrderStatus from) {
        assertTrue(from.canTransitionTo(OrderStatus.REFUNDING),
                from + " 在 OrderMapper.markRefunding 的 WHERE IN 中，枚举必须同步放行");
    }

    @Test
    @DisplayName("REFUNDING 的唯一正常终态是 REFUNDED")
    void refundingOnlyGoesToRefunded() {
        assertTrue(OrderStatus.REFUNDING.canTransitionTo(OrderStatus.REFUNDED));
        assertFalse(OrderStatus.REFUNDING.canTransitionTo(OrderStatus.CANCELLED),
                "REFUNDING 不得包含 CANCELLED（R-02）");
        assertFalse(OrderStatus.REFUNDING.canTransitionTo(OrderStatus.PAID),
                "拒绝/部分退款的原状态恢复走 CAS SQL，不走状态机");
        assertFalse(OrderStatus.REFUNDING.canTransitionTo(OrderStatus.COMPLETED));
    }

    @Test
    @DisplayName("CANCELLED / REFUNDED 为终态，不可发起退款")
    void terminalStatusesCannotRefund() {
        assertFalse(OrderStatus.CANCELLED.canTransitionTo(OrderStatus.REFUNDING));
        assertFalse(OrderStatus.REFUNDED.canTransitionTo(OrderStatus.REFUNDING));
    }

    @Test
    @DisplayName("常规主流程迁移保持单向")
    void mainFlowTransitions() {
        assertTrue(OrderStatus.PENDING_PAYMENT.canTransitionTo(OrderStatus.PAID));
        assertTrue(OrderStatus.PAID.canTransitionTo(OrderStatus.PENDING_SHIPMENT));
        assertTrue(OrderStatus.PENDING_SHIPMENT.canTransitionTo(OrderStatus.SHIPPED));
        assertTrue(OrderStatus.SHIPPED.canTransitionTo(OrderStatus.COMPLETED));
        assertFalse(OrderStatus.PAID.canTransitionTo(OrderStatus.COMPLETED));
    }
}

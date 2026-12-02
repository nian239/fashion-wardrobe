package com.example.fashion.order.domain;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * 订单状态枚举与状态机。
 * 主流程：待付款 → 已付款 → 待发货 → 待收货 → 已完成；任意可退节点支持取消。
 * 已完成订单同样可发起售后退款（COMPLETED → REFUNDING），与 OrderMapper.markRefunding 的 SQL 口径一致。
 * REFUNDING / REFUNDED 已随退款流程接入，不再是预留状态。
 */
public enum OrderStatus {

    PENDING_PAYMENT("待付款"),
    PAID("已付款"),
    PENDING_SHIPMENT("待发货"),
    SHIPPED("待收货"),
    COMPLETED("已完成"),
    CANCELLED("已取消"),
    REFUNDING("退款中"),
    REFUNDED("已退款");

    private final String label;

    OrderStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    /** 合法迁移表：key 为当前状态，value 为可到达状态集合 */
    private static final Map<OrderStatus, Set<OrderStatus>> TRANSITIONS = Map.of(
            PENDING_PAYMENT, EnumSet.of(PAID, CANCELLED),
            PAID, EnumSet.of(PENDING_SHIPMENT, CANCELLED, REFUNDING),
            PENDING_SHIPMENT, EnumSet.of(SHIPPED, REFUNDING),
            SHIPPED, EnumSet.of(COMPLETED, REFUNDING),
            REFUNDING, EnumSet.of(REFUNDED),
            COMPLETED, EnumSet.of(REFUNDING),
            CANCELLED, EnumSet.noneOf(OrderStatus.class),
            REFUNDED, EnumSet.noneOf(OrderStatus.class));

    /**
     * 常规单向状态迁移判定。
     * <p>
     * 注意：退款被拒 / 部分退款完成后，订单会从 REFUNDING 回到「退款前的任意状态」，
     * 这类回退无法在静态迁移表中表达，由 RefundService 依据 RefundRequest.prevStatus
     * 通过 OrderMapper.restoreFromRefunding 的 CAS 更新直接恢复，<b>不走</b> canTransitionTo。
     * 因此 REFUNDING 的迁移集只包含正常终态 REFUNDED，不要为了表达回退而添加其它目标。
     */
    public boolean canTransitionTo(OrderStatus target) {
        Set<OrderStatus> allowed = TRANSITIONS.get(this);
        return allowed != null && allowed.contains(target);
    }

    public static OrderStatus of(String value) {
        for (OrderStatus status : values()) {
            if (status.name().equals(value)) {
                return status;
            }
        }
        throw new IllegalArgumentException("未知订单状态：" + value);
    }
}

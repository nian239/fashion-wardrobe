package com.example.fashion.order.domain;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Data
public class Order {
    private Long id;
    private String orderNo;
    private Long userId;
    private Long merchantId;
    private BigDecimal totalAmount;
    private String status;
    private String cancelReason;
    private String refundStatus;
    private String receiverName;
    private String receiverPhone;
    private String receiverAddress;
    /** 快递公司（商家发货填写） */
    private String expressCompany;
    /** 快递单号（商家发货填写，买家可见） */
    private String trackingNo;
    /** 派送节点时间（04 物流时间线，模拟值） */
    private LocalDateTime deliveredAt;
    private LocalDateTime createdAt;
    private LocalDateTime paidAt;
    private LocalDateTime shippedAt;
    private LocalDateTime completedAt;
    private LocalDateTime cancelledAt;

    /** 非表字段 */
    private List<OrderItem> items;
    private String merchantName;
    private String statusText;
}

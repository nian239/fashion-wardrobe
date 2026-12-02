package com.example.fashion.order.domain;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 退款申请（P0-3 / 设计 04）：买家提交 → 商家审核 → 状态回写 → 库存回补。
 */
@Data
public class RefundRequest {

    public static final String TYPE_ONLY_REFUND = "ONLY_REFUND";
    public static final String TYPE_RETURN_REFUND = "RETURN_REFUND";

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_APPROVED = "APPROVED";
    public static final String STATUS_REJECTED = "REJECTED";
    public static final String STATUS_COMPLETED = "COMPLETED";

    private Long id;
    private String refundNo;
    private Long orderId;
    private Long orderItemId;
    private Long userId;
    private Long merchantId;
    private String type;
    private BigDecimal amount;
    private String reason;
    /** JSON 数组：凭证图片相对路径 */
    private String evidence;
    private String status;
    /** 申请退款瞬间订单的真实状态（PAID/PENDING_SHIPMENT/SHIPPED/COMPLETED），用于拒绝/部分退款完成后原样恢复 */
    private String prevStatus;
    private String rejectReason;
    private String returnAddr;
    private String returnCompany;
    private String returnTracking;
    private LocalDateTime auditedAt;
    private LocalDateTime createdAt;

    /** 非表字段：关联订单号，便于列表展示 */
    private String orderNo;
}

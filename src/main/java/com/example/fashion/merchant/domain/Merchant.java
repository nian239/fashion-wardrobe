package com.example.fashion.merchant.domain;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 商家（含自助入驻申请状态机）。
 * 状态：PENDING 待审核 / APPROVED 已通过 / REJECTED 已驳回 / DISABLED 已禁用。
 */
@Data
public class Merchant {

    /** 待审核 */
    public static final String STATUS_PENDING = "PENDING";
    /** 审核通过 */
    public static final String STATUS_APPROVED = "APPROVED";
    /** 审核驳回 */
    public static final String STATUS_REJECTED = "REJECTED";
    /** 已禁用 */
    public static final String STATUS_DISABLED = "DISABLED";

    private Long id;
    private Long userId;
    private String merchantName;
    /** 联系人 */
    private String contact;
    /** 联系电话 */
    private String contactPhone;
    /** 主营类目：TOP/BOTTOM/OUTER/DRESS/SHOES/BAG/ACCESSORY/MULTI */
    private String mainCategory;
    /** 营业执照号（必填，人工审核） */
    private String businessLicense;
    /** PENDING / APPROVED / REJECTED / DISABLED */
    private String status;
    /** 最近一次驳回原因（申请人可见，重提后清空） */
    private String rejectReason;
    /** 最近一次提交申请时间 */
    private LocalDateTime appliedAt;
    /** 最近一次审核时间 */
    private LocalDateTime auditedAt;
    private LocalDateTime createdAt;
}

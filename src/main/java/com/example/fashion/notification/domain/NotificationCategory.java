package com.example.fashion.notification.domain;

/**
 * 通知大类（前端 Tab 用）。
 * <p>
 * 两级分类：category 用于前端分类 Tab，event_code 用于后端事件路由与频率控制。
 */
public enum NotificationCategory {

    /** 交易物流：下单、支付、发货、退款、超时取消 */
    TRADE,
    /** 审核通知：入驻审核、商品审核、评价审核 */
    AUDIT,
    /** 系统消息：账号状态、平台公告 */
    SYSTEM;

    public static boolean isValid(String code) {
        if (code == null || code.isBlank()) {
            return false;
        }
        for (NotificationCategory c : values()) {
            if (c.name().equals(code.trim().toUpperCase())) {
                return true;
            }
        }
        return false;
    }

    public static String normalize(String code) {
        return code == null ? null : code.trim().toUpperCase();
    }
}

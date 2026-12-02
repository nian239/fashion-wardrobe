package com.example.fashion.notification.domain;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 站内通知。
 * <p>
 * user_id 指向 user.id（三角色共用一张 user 表）；
 * category + event_code 构成两级分类（Tab / 事件路由）；
 * link_url 只允许同源相对路径。
 */
@Data
public class Notification {

    private Long id;
    /** 接收人 userId */
    private Long userId;
    /** 兼容旧字段，取值 = event_code */
    private String type;
    /** 大类：TRADE / AUDIT / SYSTEM */
    private String category;
    /** 具体事件码 */
    private String eventCode;
    /** 关联业务类型：ORDER / REFUND / PRODUCT / MERCHANT / REVIEW / STOCK / USER / SYSTEM */
    private String bizType;
    /** 关联业务主键 */
    private Long bizId;
    /** 点击跳转地址（同源相对路径） */
    private String linkUrl;
    /** JSON 附加数据：尺码 / 商品名快照等 */
    private String extra;
    private String title;
    private String content;
    /** 0 未读 / 1 已读 */
    private Integer isRead;
    /** 首次标记为已读的时间 */
    private LocalDateTime readAt;
    private LocalDateTime createdAt;
}

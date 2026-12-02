package com.example.fashion.notification.domain;

/**
 * 通知事件码（全站统一事件出口，设计 01 §3）。
 * <p>
 * 每个事件自带：所属大类、标题模板、正文模板、关联业务类型、跳转地址模板。
 * 模板中的 <code>{xxx}</code> 占位符由 {@code NotificationService} 在生成通知时替换为真实值，
 * 并把原始值写入 extra（JSON），便于前端做富展示。
 */
public enum NotificationEvent {

    /* ---------------- 交易类 TRADE ---------------- */

    ORDER_PAID(NotificationCategory.TRADE, "支付成功",
            "订单 {orderNo} 已付款，我们会尽快为你发货", "ORDER", "/orders.html?id={orderId}"),
    ORDER_SHIPPED(NotificationCategory.TRADE, "宝贝已发货",
            "订单 {orderNo} 已发货：{company} {trackingNo}", "ORDER", "/orders.html?id={orderId}"),
    ORDER_COMPLETED(NotificationCategory.TRADE, "订单已完成",
            "订单 {orderNo} 已完成，来评价一下吧", "ORDER", "/product.html?id={productId}"),
    ORDER_CANCELLED(NotificationCategory.TRADE, "订单已取消",
            "订单 {orderNo} 已取消{reason}，款项将原路退回", "ORDER", "/orders.html?id={orderId}"),
    REFUND_APPLIED(NotificationCategory.TRADE, "新的退款申请",
            "订单 {orderNo} 收到退款申请，请及时处理", "REFUND", "/merchant.html#refund"),
    REFUND_APPROVED(NotificationCategory.TRADE, "退款已通过",
            "订单 {orderNo} 的退款申请已通过", "REFUND", "/orders.html?id={orderId}"),
    REFUND_REJECTED(NotificationCategory.TRADE, "退款被拒绝",
            "订单 {orderNo} 的退款申请被拒绝：{reason}", "REFUND", "/orders.html?id={orderId}"),
    REFUND_SUCCEEDED(NotificationCategory.TRADE, "退款已完成",
            "订单 {orderNo} 退款 ¥{amount} 已完成", "REFUND", "/orders.html?id={orderId}"),
    RESTOCK_ALERT(NotificationCategory.TRADE, "你关注的尺码到货啦",
            "{productName} 的 {size} 码补货了，快来看看", "PRODUCT", "/product.html?id={productId}"),

    /* ---------------- 审核类 AUDIT ---------------- */

    MERCHANT_APPLY(NotificationCategory.AUDIT, "新的入驻申请",
            "{merchantName} 提交了入驻申请，请审核", "MERCHANT", "/admin.html#audit"),
    MERCHANT_APPROVED(NotificationCategory.AUDIT, "入驻申请已通过",
            "恭喜，{shopName} 已开通，可以开始发布商品了", "MERCHANT", "/merchant.html"),
    MERCHANT_REJECTED(NotificationCategory.AUDIT, "入驻申请被驳回",
            "驳回原因：{reason}，可修改后重新提交", "MERCHANT", "/merchant.html"),
    MERCHANT_DISABLED(NotificationCategory.AUDIT, "店铺已被停用",
            "你的店铺已被停用，原因：{reason}，如有疑问请联系平台", "MERCHANT", "/merchant.html"),
    PRODUCT_AUDITED(NotificationCategory.AUDIT, "商品审核结果",
            "商品「{productName}」{result}，{remark}", "PRODUCT", "/merchant.html#products"),
    REVIEW_AUDITED(NotificationCategory.AUDIT, "评价审核结果",
            "你对「{productName}」的评价{result}，{remark}", "REVIEW", "/orders.html"),
    /** 社区第二批：帖子审核结果（通过/拒绝均通知作者） */
    AUDIT_RESULT(NotificationCategory.AUDIT, "帖子审核结果",
            "你的帖子「{postTitle}」{result}，{remark}", "POST", "/post.html?id={postId}"),
    /** 社区第二批：举报处理结果（通知举报人） */
    REPORT_RESULT(NotificationCategory.AUDIT, "举报处理结果",
            "你对「{targetTitle}」的举报已处理：{result}，{remark}", "POST", "/community.html"),

    /* ---------------- 系统类 SYSTEM ---------------- */

    ACCOUNT_DISABLED(NotificationCategory.SYSTEM, "账号状态变更",
            "你的账号已被停用，如有疑问请联系平台客服", "USER", null),
    /** 新增方向第一批：关注风格分区成功回执 */
    ZONE_FOLLOWED(NotificationCategory.SYSTEM, "已关注风格分区",
            "你已关注「{zoneName}」，新上架单品可在分区页查看", "ZONE", "/zone.html?id={zoneId}"),
    /** 新增方向第一批：发起帮我选投票回执（同时作为 24h 限流留痕） */
    HELP_VOTE_CREATED(NotificationCategory.SYSTEM, "投票已发起",
            "你的投票「{title}」已开启，24 小时内只能发起一次", "HELP_VOTE", "/vote.html?id={voteId}"),
    /** 新增方向第一批：投票收到新票/新建议 */
    HELP_VOTE_BALLOT(NotificationCategory.SYSTEM, "收到新的帮我选建议",
            "「{title}」收到 {voterName} 的建议：{comment}", "HELP_VOTE", "/vote.html?id={voteId}"),
    /** 社区第二批：帖子收到评论 */
    COMMENT(NotificationCategory.SYSTEM, "帖子收到新评论",
            "{actorName} 评论了你的帖子「{postTitle}」：{comment}", "POST", "/post.html?id={postId}"),
    /** 社区第二批：帖子收到点赞 */
    LIKE(NotificationCategory.SYSTEM, "帖子收到新点赞",
            "{actorName} 赞了你的帖子「{postTitle}」", "POST", "/post.html?id={postId}"),
    /** 玩法层：徽章/图鉴解锁 */
    BADGE_GRANTED(NotificationCategory.SYSTEM, "解锁新徽章",
            "你解锁了「{badgeName}」徽章（来源：{source}）", "BADGE", "/profile.html#badges"),
    SYSTEM_NOTICE(NotificationCategory.SYSTEM, "{title}", "{content}", "SYSTEM", null);

    private final NotificationCategory category;
    private final String titleTemplate;
    private final String contentTemplate;
    private final String bizType;
    private final String linkTemplate;

    NotificationEvent(NotificationCategory category, String titleTemplate, String contentTemplate,
                      String bizType, String linkTemplate) {
        this.category = category;
        this.titleTemplate = titleTemplate;
        this.contentTemplate = contentTemplate;
        this.bizType = bizType;
        this.linkTemplate = linkTemplate;
    }

    public NotificationCategory getCategory() {
        return category;
    }

    public String getTitleTemplate() {
        return titleTemplate;
    }

    public String getContentTemplate() {
        return contentTemplate;
    }

    public String getBizType() {
        return bizType;
    }

    public String getLinkTemplate() {
        return linkTemplate;
    }

    public String getCode() {
        return name();
    }
}

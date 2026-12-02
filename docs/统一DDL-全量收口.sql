-- ============================================================
-- 女性服饰电商与智能穿搭衣帽间系统 —— MySQL 8.0 统一建表脚本（细致化全量收口）
-- 生成日期：2026-11-17 · 版本：v2.0（合并四批细致化设计的所有 DDL 变更）
-- 特性：全部 CREATE TABLE IF NOT EXISTS，可重复启动执行（幂等）
-- 引擎：InnoDB / 字符集：utf8mb4
-- ★ 用法：DROP 原库后重建，用本文件整体替换 src/main/resources/schema.sql，
--         然后重新播种（DataInitializer 会建种子数据）。禁止分次改表。
-- ★ 相对 v1.0 的变更点见文末「变更汇总」，共新增 8 表、改造 8 表、新增 6 项配置。
-- ============================================================

-- ---------- M1 用户与身份 ----------
CREATE TABLE IF NOT EXISTS `user` (
    id            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '用户ID',
    username      VARCHAR(50)  NOT NULL COMMENT '登录名',
    password_hash VARCHAR(100) NOT NULL COMMENT 'BCrypt 密码哈希',
    nickname      VARCHAR(50)           DEFAULT NULL,
    phone         VARCHAR(20)           DEFAULT NULL,
    role          VARCHAR(20)  NOT NULL COMMENT 'USER / MERCHANT / ADMIN（单角色模型）',
    status        VARCHAR(20)  NOT NULL DEFAULT 'ENABLED' COMMENT 'ENABLED / DISABLED',
    created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_username (username)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '用户表';

CREATE TABLE IF NOT EXISTS guest_session (
    id             BIGINT      NOT NULL AUTO_INCREMENT,
    guest_id       VARCHAR(64) NOT NULL COMMENT '游客标识（UUID）',
    created_at     TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_active_at TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    merged_user_id BIGINT               DEFAULT NULL COMMENT '已合并到的用户ID',
    PRIMARY KEY (id),
    UNIQUE KEY uk_guest_id (guest_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '游客会话表';

CREATE TABLE IF NOT EXISTS user_body_profile (
    id             BIGINT      NOT NULL AUTO_INCREMENT,
    user_id        BIGINT      NOT NULL,
    height         DECIMAL(5, 1)        DEFAULT NULL COMMENT '身高 cm',
    weight         DECIMAL(5, 1)        DEFAULT NULL COMMENT '体重 kg',
    bust           DECIMAL(5, 1)        DEFAULT NULL,
    waist          DECIMAL(5, 1)        DEFAULT NULL,
    hip            DECIMAL(5, 1)        DEFAULT NULL,
    shoulder       DECIMAL(5, 1)        DEFAULT NULL,
    body_type      VARCHAR(20)          DEFAULT NULL COMMENT 'PEAR/APPLE/HOURGLASS/RECTANGLE/INVERTED_TRIANGLE',
    fit_preference VARCHAR(20) NOT NULL DEFAULT 'FIT' COMMENT 'LOOSE / FIT / TIGHT',
    updated_at     TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_body_profile_user (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '身材档案表';

-- ---------- M2 商家与店铺 ----------
CREATE TABLE IF NOT EXISTS merchant (
    id               BIGINT       NOT NULL AUTO_INCREMENT,
    user_id          BIGINT       NOT NULL COMMENT '申请账号ID（uk 唯一）',
    merchant_name    VARCHAR(100) NOT NULL,
    contact          VARCHAR(50)           DEFAULT NULL,
    contact_phone    VARCHAR(20)           DEFAULT NULL,
    main_category    VARCHAR(20)           DEFAULT NULL,
    business_license VARCHAR(60)           DEFAULT NULL,
    status           VARCHAR(20)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/REJECTED/DISABLED',
    reject_reason    VARCHAR(200)          DEFAULT NULL,
    applied_at       TIMESTAMP             DEFAULT NULL,
    audited_at       TIMESTAMP             DEFAULT NULL,
    created_at       TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_merchant_user (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '商家表（含入驻状态机）';

CREATE TABLE IF NOT EXISTS shop (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    merchant_id BIGINT       NOT NULL,
    shop_name   VARCHAR(100) NOT NULL,
    description VARCHAR(500)          DEFAULT NULL,
    logo_url    VARCHAR(255)          DEFAULT NULL,
    status      VARCHAR(20)  NOT NULL DEFAULT 'OPEN' COMMENT 'PENDING/OPEN/CLOSED',
    created_at  TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_shop_merchant (merchant_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '店铺表';

-- ---------- M3 商品 / SKU / 尺码规格 ----------
CREATE TABLE IF NOT EXISTS product (
    id               BIGINT         NOT NULL AUTO_INCREMENT,
    merchant_id      BIGINT         NOT NULL,
    shop_id          BIGINT                  DEFAULT NULL,
    name             VARCHAR(120)   NOT NULL,
    subtitle         VARCHAR(200)            DEFAULT NULL,
    description      TEXT,
    price            DECIMAL(10, 2) NOT NULL,
    category         VARCHAR(20)    NOT NULL COMMENT '品类枚举，唯一来源=后端 Category 枚举（TR-2）',
    color_code       VARCHAR(20)    NOT NULL,
    season           VARCHAR(20)             DEFAULT NULL,
    status           VARCHAR(20)    NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/ON_SALE/OFF_SALE/REJECTED',
    audit_remark     VARCHAR(255)            DEFAULT NULL,
    cover_url        VARCHAR(255)            DEFAULT NULL,
    sales            INT            NOT NULL DEFAULT 0,
    off_shelf_reason VARCHAR(20)             DEFAULT NULL COMMENT '★04新增 下架原因：MANUAL主动/DISABLE停业连锁/NULL',
    created_at       TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at       TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_product_status (status),
    KEY idx_product_category (category),
    KEY idx_product_merchant (merchant_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '商品表';

CREATE TABLE IF NOT EXISTS product_sku (
    id         BIGINT         NOT NULL AUTO_INCREMENT,
    product_id BIGINT         NOT NULL,
    sku_code   VARCHAR(60)    NOT NULL,
    size_label VARCHAR(20)    NOT NULL COMMENT 'XS/S/M/L/XL/均码',
    price      DECIMAL(10, 2) NOT NULL,
    stock      INT            NOT NULL DEFAULT 0,
    version    INT            NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    enabled    TINYINT(1)     NOT NULL DEFAULT 1 COMMENT '★05新增 SKU启用（停用替代删除，保护历史订单）',
    created_at TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_sku_code (sku_code),
    KEY idx_sku_product (product_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '商品SKU表（含库存乐观锁与启用标记）';

CREATE TABLE IF NOT EXISTS size_spec (
    id           BIGINT NOT NULL AUTO_INCREMENT,
    sku_id       BIGINT NOT NULL,
    chest_min    DECIMAL(5, 1) DEFAULT NULL,
    chest_max    DECIMAL(5, 1) DEFAULT NULL,
    waist_min    DECIMAL(5, 1) DEFAULT NULL,
    waist_max    DECIMAL(5, 1) DEFAULT NULL,
    hip_min      DECIMAL(5, 1) DEFAULT NULL,
    hip_max      DECIMAL(5, 1) DEFAULT NULL,
    shoulder_min DECIMAL(5, 1) DEFAULT NULL,
    shoulder_max DECIMAL(5, 1) DEFAULT NULL,
    length_min   DECIMAL(5, 1) DEFAULT NULL,
    length_max   DECIMAL(5, 1) DEFAULT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_size_spec_sku (sku_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '结构化尺码规格表';

CREATE TABLE IF NOT EXISTS tag (
    id      BIGINT      NOT NULL AUTO_INCREMENT,
    type    VARCHAR(20) NOT NULL COMMENT 'STYLE / SEASON / COLOR',
    name    VARCHAR(40) NOT NULL,
    code    VARCHAR(40) NOT NULL,
    sort_no INT         NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_tag_type_code (type, code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '标签字典表';

CREATE TABLE IF NOT EXISTS product_tag (
    id         BIGINT NOT NULL AUTO_INCREMENT,
    product_id BIGINT NOT NULL,
    tag_id     BIGINT NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_product_tag (product_id, tag_id),
    KEY idx_product_tag_tag (tag_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '商品-标签关联表';

-- ---------- M8 衣帽间（我的资产 + 我的组合） ----------
CREATE TABLE IF NOT EXISTS wardrobe_room (
    id           BIGINT      NOT NULL AUTO_INCREMENT,
    owner_type   VARCHAR(10) NOT NULL COMMENT 'USER',
    owner_id     VARCHAR(64) NOT NULL COMMENT 'userId 字符串',
    room_name    VARCHAR(60) NOT NULL,
    style_tag_id BIGINT               DEFAULT NULL,
    cover_url    VARCHAR(255)         DEFAULT NULL,
    sort_no      INT         NOT NULL DEFAULT 0,
    created_at   TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_room_owner (owner_type, owner_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '衣橱场景分组表';

CREATE TABLE IF NOT EXISTS wardrobe_item (
    id              BIGINT       NOT NULL AUTO_INCREMENT,
    owner_type      VARCHAR(10)  NOT NULL DEFAULT 'USER',
    owner_id        VARCHAR(64)  NOT NULL,
    product_id      BIGINT                DEFAULT NULL,
    room_id         BIGINT                DEFAULT NULL,
    order_id        BIGINT                DEFAULT NULL,
    order_item_id   BIGINT                DEFAULT NULL COMMENT '入库幂等去重键',
    name            VARCHAR(120) NOT NULL,
    category        VARCHAR(20)  NOT NULL,
    color_code      VARCHAR(20)  NOT NULL,
    season          VARCHAR(20)  NOT NULL DEFAULT 'ALL',
    thickness       VARCHAR(10)  NOT NULL DEFAULT 'MEDIUM',
    occasion        VARCHAR(20)  NOT NULL DEFAULT 'CASUAL',
    image_url       VARCHAR(255)          DEFAULT NULL,
    size_label      VARCHAR(20)           DEFAULT NULL,
    source          VARCHAR(10)  NOT NULL DEFAULT 'MANUAL',
    status          VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    purchase_price  DECIMAL(10,2)         DEFAULT NULL COMMENT '★06新增 入手价（cost-per-wear 分子）',
    purchase_date   DATE                  DEFAULT NULL COMMENT '★06新增 入手日期',
    wear_count      INT          NOT NULL DEFAULT 0 COMMENT '★06新增 穿着次数（冗余计数）',
    created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_item_owner (owner_type, owner_id, category, status),
    KEY idx_item_order (order_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '衣橱衣物表';

CREATE TABLE IF NOT EXISTS wardrobe_outfit (
    id                 BIGINT      NOT NULL AUTO_INCREMENT,
    owner_type         VARCHAR(10) NOT NULL,
    owner_id           VARCHAR(64) NOT NULL,
    room_id            BIGINT               DEFAULT NULL,
    top_item_id        BIGINT               DEFAULT NULL,
    bottom_item_id     BIGINT               DEFAULT NULL,
    dress_item_id      BIGINT               DEFAULT NULL COMMENT '★06新增 连衣裙（占上装区）',
    shoes_item_id      BIGINT               DEFAULT NULL COMMENT '★06新增 鞋（缺件补齐用）',
    bag_item_id        BIGINT               DEFAULT NULL,
    accessory_item_ids VARCHAR(500)         DEFAULT NULL COMMENT 'JSON 数组',
    outfit_name        VARCHAR(80)          DEFAULT NULL,
    preview_url        VARCHAR(255)         DEFAULT NULL,
    created_at         TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_outfit_owner (owner_type, owner_id),
    KEY idx_outfit_room (room_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '搭配方案表';

CREATE TABLE IF NOT EXISTS user_wishlist (
    id            BIGINT      NOT NULL AUTO_INCREMENT,
    owner_type    VARCHAR(10) NOT NULL,
    owner_id      VARCHAR(64) NOT NULL,
    product_id    BIGINT      NOT NULL,
    watched_sku_id BIGINT              DEFAULT NULL COMMENT '★01新增 关注的缺货SKU',
    watched_size  VARCHAR(20)          DEFAULT NULL COMMENT '★01新增 关注尺码快照',
    alert_enabled TINYINT(1)  NOT NULL DEFAULT 0 COMMENT '★01新增 到货提醒开关',
    last_alert_at TIMESTAMP            DEFAULT NULL COMMENT '★01新增 最近提醒时间（24h频率控制）',
    created_at    TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_wishlist (owner_id, product_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '想买收藏表（含到货提醒订阅）';

CREATE TABLE IF NOT EXISTS color_harmony (
    id            BIGINT      NOT NULL AUTO_INCREMENT,
    color_a       VARCHAR(20) NOT NULL,
    color_b       VARCHAR(20) NOT NULL,
    harmony_score INT         NOT NULL,
    remark        VARCHAR(100)         DEFAULT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_color_pair (color_a, color_b)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '颜色协调矩阵';

CREATE TABLE IF NOT EXISTS wardrobe_pref (
    user_id          BIGINT  NOT NULL COMMENT '★06新增 用户衣橱偏好',
    fill_hint_enabled TINYINT(1) NOT NULL DEFAULT 1 COMMENT '缺件补齐提示开关',
    PRIMARY KEY (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '衣橱用户偏好表';

-- ---------- M7 订单 / 购物车 ----------
CREATE TABLE IF NOT EXISTS cart_item (
    id         BIGINT    NOT NULL AUTO_INCREMENT,
    user_id    BIGINT    NOT NULL,
    product_id BIGINT    NOT NULL,
    sku_id     BIGINT    NOT NULL,
    quantity   INT       NOT NULL DEFAULT 1,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_cart_sku (user_id, sku_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '购物车表';

CREATE TABLE IF NOT EXISTS orders (
    id               BIGINT         NOT NULL AUTO_INCREMENT,
    order_no         VARCHAR(40)    NOT NULL,
    user_id          BIGINT         NOT NULL,
    merchant_id      BIGINT                  DEFAULT NULL,
    total_amount     DECIMAL(10, 2) NOT NULL,
    status           VARCHAR(30)    NOT NULL COMMENT 'PENDING_PAYMENT/PAID/PENDING_SHIPMENT/SHIPPED/COMPLETED/CANCELLED/REFUNDING/REFUNDED',
    cancel_reason    VARCHAR(200)            DEFAULT NULL,
    refund_status    VARCHAR(20)             DEFAULT NULL COMMENT 'PENDING/APPROVED/REJECTED/COMPLETED',
    receiver_name    VARCHAR(40)             DEFAULT NULL,
    receiver_phone   VARCHAR(20)             DEFAULT NULL,
    receiver_address VARCHAR(255)            DEFAULT NULL,
    express_company  VARCHAR(60)             DEFAULT NULL,
    tracking_no      VARCHAR(60)             DEFAULT NULL,
    delivered_at     TIMESTAMP               DEFAULT NULL COMMENT '★04新增 派送节点时间（模拟）',
    created_at       TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    paid_at          TIMESTAMP               DEFAULT NULL,
    shipped_at       TIMESTAMP               DEFAULT NULL,
    completed_at     TIMESTAMP               DEFAULT NULL,
    cancelled_at     TIMESTAMP               DEFAULT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_order_no (order_no),
    KEY idx_orders_user (user_id),
    KEY idx_orders_merchant (merchant_id),
    KEY idx_orders_status (status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '订单主表';

CREATE TABLE IF NOT EXISTS order_item (
    id           BIGINT         NOT NULL AUTO_INCREMENT,
    order_id     BIGINT         NOT NULL,
    product_id   BIGINT         NOT NULL,
    sku_id       BIGINT         NOT NULL,
    product_name VARCHAR(120)   NOT NULL,
    size_label   VARCHAR(20)             DEFAULT NULL,
    price        DECIMAL(10, 2) NOT NULL,
    quantity     INT            NOT NULL,
    image_url    VARCHAR(255)            DEFAULT NULL,
    PRIMARY KEY (id),
    KEY idx_order_item_order (order_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '订单明细表';

-- ---------- 系统配置 ----------
CREATE TABLE IF NOT EXISTS app_config (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    config_key   VARCHAR(60)  NOT NULL,
    config_value VARCHAR(255) NOT NULL,
    remark       VARCHAR(120)          DEFAULT NULL,
    updated_at   TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_config_key (config_key)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '系统参数表';

-- ★ 详见文末「配置种子」段落（6 项新增配置）

-- ============================================================
-- 以下为细致化新增表（8 张）
-- ============================================================

-- ---------- 04 交易履约 ----------
CREATE TABLE IF NOT EXISTS refund_request (
    id             BIGINT        NOT NULL AUTO_INCREMENT,
    refund_no      VARCHAR(40)   NOT NULL COMMENT '退款单号',
    order_id       BIGINT        NOT NULL,
    order_item_id  BIGINT                 DEFAULT NULL COMMENT '退款明细（整单退款为 NULL）',
    user_id        BIGINT        NOT NULL,
    merchant_id    BIGINT                 DEFAULT NULL,
    type           VARCHAR(20)   NOT NULL COMMENT 'ONLY_REFUND / RETURN_REFUND',
    amount         DECIMAL(10,2) NOT NULL COMMENT '申请退款金额（后端计算）',
    reason         VARCHAR(200)  NOT NULL,
    evidence       VARCHAR(1000)          DEFAULT NULL COMMENT 'JSON 凭证图片路径数组，最多6张',
    status         VARCHAR(20)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/REJECTED/COMPLETED',
    prev_status    VARCHAR(30)            DEFAULT NULL COMMENT '申请退款时订单的真实状态，供拒绝/部分退款完成后原样恢复',
    reject_reason  VARCHAR(200)           DEFAULT NULL,
    return_addr    VARCHAR(255)           DEFAULT NULL COMMENT '退货地址',
    return_company VARCHAR(60)            DEFAULT NULL COMMENT '★买家回填退货物流-公司',
    return_tracking VARCHAR(60)           DEFAULT NULL COMMENT '★买家回填退货物流-单号',
    audited_at     TIMESTAMP              DEFAULT NULL,
    created_at     TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_refund_no (refund_no),
    KEY idx_refund_order (order_id),
    KEY idx_refund_merchant (merchant_id, status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '退款申请表';

CREATE TABLE IF NOT EXISTS user_address (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    user_id    BIGINT      NOT NULL,
    receiver   VARCHAR(40) NOT NULL,
    phone      VARCHAR(20) NOT NULL,
    province   VARCHAR(40)          DEFAULT NULL,
    city       VARCHAR(40)          DEFAULT NULL,
    district   VARCHAR(40)          DEFAULT NULL,
    detail     VARCHAR(255) NOT NULL,
    is_default TINYINT(1)  NOT NULL DEFAULT 0,
    created_at TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_addr_user (user_id, is_default)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '用户收货地址簿';

-- ---------- 05 转化运营 ----------
CREATE TABLE IF NOT EXISTS browse_history (
    id         BIGINT    NOT NULL AUTO_INCREMENT,
    user_id    BIGINT    NOT NULL,
    product_id BIGINT    NOT NULL,
    viewed_at  TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_history_user_product (user_id, product_id),
    KEY idx_history_user_time (user_id, viewed_at DESC)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '浏览足迹表';

CREATE TABLE IF NOT EXISTS review_helpful (
    id         BIGINT    NOT NULL AUTO_INCREMENT,
    review_id  BIGINT    NOT NULL,
    user_id    BIGINT    NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_helpful_review_user (review_id, user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '评价有帮助去重表';

-- ---------- 06 衣橱灵魂 ----------
CREATE TABLE IF NOT EXISTS wear_record (
    id        BIGINT NOT NULL AUTO_INCREMENT,
    user_id   BIGINT NOT NULL,
    outfit_id BIGINT          DEFAULT NULL COMMENT '搭配ID（整套穿）',
    item_id   BIGINT          DEFAULT NULL COMMENT '单品ID（单件穿）',
    worn_at   DATE   NOT NULL,
    PRIMARY KEY (id),
    KEY idx_wear_user_date (user_id, worn_at DESC)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '穿着记录表';

CREATE TABLE IF NOT EXISTS outfit_feedback (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    user_id    BIGINT      NOT NULL,
    outfit_id  BIGINT      NOT NULL,
    feedback   VARCHAR(20) NOT NULL COMMENT 'LIKE / DISLIKE',
    created_at TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_feedback_user_outfit (user_id, outfit_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '搭配反馈表';

CREATE TABLE IF NOT EXISTS style_preference (
    user_id    BIGINT      NOT NULL,
    color_code VARCHAR(20) NOT NULL,
    category   VARCHAR(20) NOT NULL,
    score      INT         NOT NULL DEFAULT 0 COMMENT 'LIKE+2 / DISLIKE-1 累计',
    PRIMARY KEY (user_id, color_code, category)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '风格偏好权重表';

-- ============================================================
-- 改造的预留表（order_review 扩展 13 字段；notification 扩展 7 字段）
-- ============================================================
CREATE TABLE IF NOT EXISTS order_review (
    id               BIGINT       NOT NULL AUTO_INCREMENT,
    order_id         BIGINT       NOT NULL,
    product_id       BIGINT       NOT NULL,
    user_id          BIGINT       NOT NULL,
    order_item_id    BIGINT                DEFAULT NULL COMMENT '★02新增 评价与单SKU一一对应',
    rating           INT                  DEFAULT NULL,
    content          VARCHAR(500)         DEFAULT NULL,
    images           VARCHAR(1000)        DEFAULT NULL COMMENT '★02新增 JSON 图片数组，最多6张',
    size_label       VARCHAR(20)          DEFAULT NULL COMMENT '★02新增 购买确认尺码（相似参考核心数据）',
    review_height    DECIMAL(5,1)         DEFAULT NULL COMMENT '★02新增 身材快照-身高',
    review_weight    DECIMAL(5,1)         DEFAULT NULL COMMENT '★02新增 身材快照-体重',
    review_body_type VARCHAR(20)          DEFAULT NULL COMMENT '★02新增 身材快照-身材类型',
    anonymous        TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '★02新增 匿名展示',
    append_content   VARCHAR(500)         DEFAULT NULL COMMENT '★02新增 追评',
    append_at        TIMESTAMP            DEFAULT NULL,
    merchant_reply   VARCHAR(500)         DEFAULT NULL COMMENT '★02新增 商家回复',
    reply_at         TIMESTAMP            DEFAULT NULL,
    audit_status     VARCHAR(20)  NOT NULL DEFAULT 'APPROVED' COMMENT '★02新增 PENDING/APPROVED/REJECTED',
    helpful_count    INT          NOT NULL DEFAULT 0 COMMENT '★02新增 有帮助计数',
    created_at       TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_review_product_audit (product_id, audit_status),
    UNIQUE KEY uk_review_order_item (order_item_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '订单评价表（含晒单/追评/回复/身材标签）';

CREATE TABLE IF NOT EXISTS notification (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    user_id    BIGINT      NOT NULL,
    type       VARCHAR(30) NOT NULL COMMENT '兼容旧字段',
    category   VARCHAR(20) NOT NULL DEFAULT 'SYSTEM' COMMENT '★01新增 TRADE/AUDIT/SYSTEM',
    event_code VARCHAR(40) NOT NULL COMMENT '★01新增 具体事件码',
    biz_type   VARCHAR(30)          DEFAULT NULL COMMENT '★01新增 ORDER/REFUND/PRODUCT/...',
    biz_id     BIGINT               DEFAULT NULL COMMENT '★01新增 业务主键',
    link_url   VARCHAR(255)         DEFAULT NULL COMMENT '★01新增 跳转地址',
    extra      VARCHAR(500)         DEFAULT NULL COMMENT '★01新增 JSON 附加数据',
    title      VARCHAR(100)         DEFAULT NULL,
    content    VARCHAR(500)         DEFAULT NULL,
    is_read    TINYINT(1)  NOT NULL DEFAULT 0,
    read_at    TIMESTAMP            DEFAULT NULL COMMENT '★01新增 已读时间',
    created_at TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_notification_user (user_id, is_read),
    KEY idx_notif_user_cat (user_id, category, is_read)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '通知表（三类事件）';

CREATE TABLE IF NOT EXISTS audit_record (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    operator_id BIGINT      NOT NULL,
    target_type VARCHAR(30) NOT NULL,
    target_id   BIGINT               DEFAULT NULL,
    action      VARCHAR(30) NOT NULL,
    remark      VARCHAR(255)         DEFAULT NULL,
    created_at  TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '预留：审核/操作留痕';

CREATE TABLE IF NOT EXISTS outfit_post (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    user_id    BIGINT       NOT NULL,
    title      VARCHAR(100)          DEFAULT NULL,
    content    VARCHAR(1000)         DEFAULT NULL,
    cover_url  VARCHAR(255)          DEFAULT NULL,
    status     VARCHAR(20)  NOT NULL DEFAULT 'PUBLISHED',
    created_at TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '预留：穿搭社区帖子';

CREATE TABLE IF NOT EXISTS outfit_post_product (
    id         BIGINT NOT NULL AUTO_INCREMENT,
    post_id    BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    PRIMARY KEY (id),
    KEY idx_post_product (post_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '预留：帖子关联商品';

CREATE TABLE IF NOT EXISTS challenge_activity (
    id       BIGINT       NOT NULL AUTO_INCREMENT,
    title    VARCHAR(100) NOT NULL,
    rule     VARCHAR(1000)         DEFAULT NULL,
    start_at TIMESTAMP             DEFAULT NULL,
    end_at   TIMESTAMP             DEFAULT NULL,
    status   VARCHAR(20)  NOT NULL DEFAULT 'DRAFT',
    PRIMARY KEY (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '预留：搭配挑战活动';

-- ============================================================
-- 配置种子（6 项新增，ON DUPLICATE 幂等；也可由 DataInitializer 播种）
-- ============================================================
INSERT INTO app_config(config_key, config_value, remark) VALUES
('review_auto_approve', 'true', '评价先显后审开关；false=先审后显'),
('similar_height_tol', '5', '相似买家身高容差 cm'),
('similar_weight_tol', '5', '相似买家体重容差 kg'),
('similar_min_sample', '10', '身材相似参考最小样本量（用户拍板≥10）'),
('order_pay_timeout_minutes', '30', '未支付订单超时取消时长（分钟）'),
('cart_discount_rules', '[{threshold:200,discount:20},{threshold:500,discount:60}]', '购物车满减梯度，取最高满足档')
ON DUPLICATE KEY UPDATE config_value=VALUES(config_value), remark=VALUES(remark);

-- ============================================================
-- 变更汇总（相对 v1.0）
-- 新增 8 表：refund_request / user_address / browse_history / review_helpful /
--            wear_record / outfit_feedback / style_preference / wardrobe_pref
-- 改造 8 表：product(+off_shelf_reason) / product_sku(+enabled) /
--            wardrobe_item(+3) / wardrobe_outfit(+2) / user_wishlist(+4) /
--            orders(+delivered_at) / order_review(+13) / notification(+7)
-- 新增配置 6 项（见上 INSERT）
-- ============================================================

-- ============================================================
-- 退款修复：refund_request 幂等补列 prev_status（R-01 / R-06）
-- 已有库只改 CREATE TABLE 定义不会生效，故沿用 information_schema +
-- 动态 SQL 模式；重复执行不会重复 ADD COLUMN。与 schema.sql 保持一致。
-- ============================================================
SET @clo_col = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'refund_request' AND COLUMN_NAME = 'prev_status');
SET @clo_sql = IF(@clo_col = 0, 'ALTER TABLE refund_request ADD COLUMN prev_status VARCHAR(30) NULL AFTER status', 'SELECT 1');
PREPARE clo_stmt FROM @clo_sql;
EXECUTE clo_stmt;
DEALLOCATE PREPARE clo_stmt;

-- ============================================================
-- 女性服饰电商与智能穿搭衣帽间系统 —— MySQL 8.0 统一建表脚本（细致化全量收口）
-- 生成日期：2026-11-17 · 版本：v2.0（合并四批细致化设计的所有 DDL 变更）
-- 特性：全部 CREATE TABLE IF NOT EXISTS，可重复启动执行（幂等）
-- 引擎：InnoDB / 字符集：utf8mb4
-- ★ 用法：DROP 原库后重建，用本文件整体替换 src/main/resources/schema.sql，
--         然后重新播种（DataInitializer 会建种子数据）。禁止分次改表。
-- ★ 相对 v1.0 的变更点见文末「变更汇总」，共新增 8 表、改造 8 表、新增 6 项配置。
-- ★ 配置种子说明：6 项新配置（app_config）由 DataInitializer.seedConfig() 播种，
--   而不是写在 schema.sql 里——schema.sql 每次启动都会执行，若在其中做
--   ON DUPLICATE KEY UPDATE 会把后台改过的配置（如 review_auto_approve、
--   order_pay_timeout_minutes）重置回默认值。播种只发生在空库首次启动，不影响持久化。
-- ============================================================

-- ---------- M1 用户与身份 ----------
CREATE TABLE IF NOT EXISTS `user` (
    id            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '用户ID',
    username      VARCHAR(50)  NOT NULL COMMENT '登录名',
    password_hash VARCHAR(100) NOT NULL COMMENT 'BCrypt 密码哈希',
    nickname      VARCHAR(50)           DEFAULT NULL,
    avatar_url    VARCHAR(255)          DEFAULT NULL COMMENT '用户头像（/upload/...），评价默认展示',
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
    id             BIGINT       NOT NULL AUTO_INCREMENT,
    user_id        BIGINT       NOT NULL,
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
    material         VARCHAR(64)             DEFAULT NULL COMMENT '材质：AI 顾问商品检索工具返回给模型',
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

-- 商品图册：电商式多图。product.cover_url 继续作为主图/列表缩略图的唯一兼容来源，
-- 图册只做多图挑选；老商品没有图册记录时详情接口仍返回 200 并回退 cover_url。
CREATE TABLE IF NOT EXISTS product_image (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    product_id BIGINT       NOT NULL,
    url        VARCHAR(255) NOT NULL COMMENT '本地图片地址（/upload/...）',
    sort_order INT          NOT NULL DEFAULT 0 COMMENT '排序，小的在前',
    created_at TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_product_image (product_id, url),
    KEY idx_product_image_product (product_id, sort_order)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '商品图册表';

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
    KEY idx_order_item_order (order_id),
    KEY idx_order_item_sku (sku_id)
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
    videos           VARCHAR(1000)        DEFAULT NULL COMMENT '买家秀视频 JSON 数组，最多2段',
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
    KEY idx_review_user (user_id),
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
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    user_id       BIGINT       NOT NULL,
    title         VARCHAR(100)          DEFAULT NULL,
    content       VARCHAR(1000)         DEFAULT NULL,
    cover_url     VARCHAR(255)          DEFAULT NULL,
    zone_id       BIGINT                DEFAULT NULL COMMENT '社区第二批补列：关联 style_zone',
    post_type     VARCHAR(20)  NOT NULL DEFAULT 'SHARE' COMMENT 'SHARE 种草分享 / DISCUSS 搭配讨论',
    audit_status  VARCHAR(20)  NOT NULL DEFAULT 'APPROVED' COMMENT 'PENDING/APPROVED/REJECTED',
    reject_reason VARCHAR(255)          DEFAULT NULL COMMENT '拒绝/下架理由，仅作者可见',
    status        VARCHAR(20)  NOT NULL DEFAULT 'PUBLISHED' COMMENT 'PUBLISHED/REMOVED',
    like_count    INT          NOT NULL DEFAULT 0 COMMENT '冗余点赞计数，事务内更新',
    created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_post_zone_audit (zone_id, audit_status),
    KEY idx_post_user (user_id),
    KEY idx_post_feed (status, audit_status, like_count)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '穿搭社区帖子（第二批补列激活）';

CREATE TABLE IF NOT EXISTS outfit_post_product (
    id         BIGINT NOT NULL AUTO_INCREMENT,
    post_id    BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    PRIMARY KEY (id),
    KEY idx_post_product (post_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '帖子拆解单品';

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
-- 配置种子（6 项新增）：由 DataInitializer.seedConfig() 播种（只在空库首次启动执行）
--   review_auto_approve / similar_height_tol / similar_weight_tol /
--   similar_min_sample / order_pay_timeout_minutes / cart_discount_rules
-- ============================================================

-- ============================================================
-- 变更汇总（相对 v1.0）
-- 新增 8 表：refund_request / user_address / browse_history / review_helpful /
--            wear_record / outfit_feedback / style_preference / wardrobe_pref
-- 改造 8 表：product(+off_shelf_reason) / product_sku(+enabled) /
--            wardrobe_item(+3) / wardrobe_outfit(+2) / user_wishlist(+4) /
--            orders(+delivered_at) / order_review(+13) / notification(+7)
-- 新增配置 6 项（见上）
-- ============================================================

-- ============================================================
-- 新增方向第一批：风格分区 + 帮我选投票（2026-11-20）
-- 仅新增表；既有 33 张表字段保持不变。全部 IF NOT EXISTS 幂等。
-- 种子数据：5 个预设分区及其标签映射由 Java 侧 ZoneSeeder 播种，
--           只在 style_zone 空表时写入，重启不会覆盖管理员改动。
-- ============================================================
CREATE TABLE IF NOT EXISTS style_zone (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    name        VARCHAR(60)  NOT NULL COMMENT '分区名称',
    description VARCHAR(255)          DEFAULT NULL COMMENT '分区说明',
    status      VARCHAR(20)  NOT NULL DEFAULT 'ENABLED' COMMENT 'ENABLED / DISABLED',
    sort_order  INT          NOT NULL DEFAULT 0 COMMENT '展示顺序，越小越靠前',
    created_at  TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_style_zone_name (name),
    KEY idx_style_zone_status_sort (status, sort_order)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '风格分区（标签的上层分组规则）';

CREATE TABLE IF NOT EXISTS zone_tag_rule (
    zone_id BIGINT NOT NULL COMMENT '分区ID',
    tag_id  BIGINT NOT NULL COMMENT 'tag.id，商家仍只打标签',
    weight  INT    NOT NULL DEFAULT 100 COMMENT '映射权重，聚合排序用',
    PRIMARY KEY (zone_id, tag_id),
    KEY idx_zone_tag_rule_tag (tag_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '分区↔标签映射（管理员维护）';

CREATE TABLE IF NOT EXISTS zone_follow (
    user_id    BIGINT      NOT NULL,
    zone_id    BIGINT      NOT NULL,
    created_at TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (zone_id, user_id),
    KEY idx_zone_follow_user (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '用户关注分区';

CREATE TABLE IF NOT EXISTS help_vote (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    user_id    BIGINT       NOT NULL COMMENT '创建者',
    title      VARCHAR(100) NOT NULL,
    question   VARCHAR(500) NOT NULL,
    status     VARCHAR(20)  NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN / CLOSED',
    created_at TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_help_vote_user_created (user_id, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '帮我选投票主表';

CREATE TABLE IF NOT EXISTS help_vote_option (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    vote_id       BIGINT       NOT NULL,
    source_type   VARCHAR(20)  NOT NULL COMMENT 'PRODUCT / WARDROBE_ITEM 二选一',
    source_id     BIGINT       NOT NULL COMMENT '来源主键（商品ID或衣橱衣物ID）',
    option_label  VARCHAR(120) NOT NULL,
    sort_order    INT          NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_vote_option_source (vote_id, source_type, source_id),
    KEY idx_vote_option_vote (vote_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '投票选项（商品或衣橱衣物）';

CREATE TABLE IF NOT EXISTS help_vote_ballot (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    vote_id    BIGINT       NOT NULL,
    option_id  BIGINT       NOT NULL,
    user_id    BIGINT       NOT NULL,
    comment    VARCHAR(500)          DEFAULT NULL COMMENT '附建议文字，可空',
    created_at TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_vote_ballot_user (vote_id, user_id),
    KEY idx_vote_ballot_option (option_id),
    KEY idx_vote_ballot_vote_created (vote_id, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '投票记录（同一用户同票唯一）';

-- ============================================================
-- 新增方向第二批：社区内容闭环（2026-11-20）
-- 仅追加新表；唯一例外为零数据预留表 outfit_post 的补列（见文件末尾幂等迁移）。
-- ============================================================
CREATE TABLE IF NOT EXISTS post_like (
    post_id    BIGINT      NOT NULL,
    user_id    BIGINT      NOT NULL,
    created_at TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (post_id, user_id),
    KEY idx_post_like_user (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '帖子点赞去重（同一用户同帖唯一）';

CREATE TABLE IF NOT EXISTS outfit_comment (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    post_id    BIGINT      NOT NULL,
    user_id    BIGINT      NOT NULL,
    content    VARCHAR(500) NOT NULL,
    status     VARCHAR(20) NOT NULL DEFAULT 'VISIBLE' COMMENT 'VISIBLE/REMOVED，举报下架时隐藏',
    created_at TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_comment_post (post_id, status, created_at),
    KEY idx_comment_user (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '社区评论（无前置审核，走举报治理）';

CREATE TABLE IF NOT EXISTS post_report (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    post_id     BIGINT               DEFAULT NULL COMMENT '与 comment_id 二选一',
    comment_id  BIGINT               DEFAULT NULL COMMENT '与 post_id 二选一',
    user_id     BIGINT      NOT NULL COMMENT '举报人',
    reason      VARCHAR(200) NOT NULL,
    status      VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/RESOLVED/REJECTED',
    result      VARCHAR(20)          DEFAULT NULL COMMENT 'REMOVED/REJECTED，管理员处理结果',
    handler_id  BIGINT               DEFAULT NULL,
    remark      VARCHAR(255)         DEFAULT NULL,
    handled_at  TIMESTAMP            DEFAULT NULL,
    created_at  TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_report_status (status, created_at),
    KEY idx_report_user (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '社区举报（帖子或评论二选一）';

-- 旧库升级：outfit_post 当前无任何功能使用，按幂等方式补齐第二批字段。
-- spring.sql.init 按分号逐条执行，PREPARE/EXECUTE 走同一连接，可重复启动。
SET @clo_col = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'outfit_post' AND COLUMN_NAME = 'zone_id');
SET @clo_sql = IF(@clo_col = 0, 'ALTER TABLE outfit_post ADD COLUMN zone_id BIGINT NULL AFTER cover_url', 'SELECT 1');
PREPARE clo_stmt FROM @clo_sql;
EXECUTE clo_stmt;
DEALLOCATE PREPARE clo_stmt;
SET @clo_col = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'outfit_post' AND COLUMN_NAME = 'post_type');
SET @clo_sql = IF(@clo_col = 0, 'ALTER TABLE outfit_post ADD COLUMN post_type VARCHAR(20) NOT NULL DEFAULT ''SHARE'' AFTER zone_id', 'SELECT 1');
PREPARE clo_stmt FROM @clo_sql;
EXECUTE clo_stmt;
DEALLOCATE PREPARE clo_stmt;
SET @clo_col = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'outfit_post' AND COLUMN_NAME = 'audit_status');
SET @clo_sql = IF(@clo_col = 0, 'ALTER TABLE outfit_post ADD COLUMN audit_status VARCHAR(20) NOT NULL DEFAULT ''APPROVED'' AFTER post_type', 'SELECT 1');
PREPARE clo_stmt FROM @clo_sql;
EXECUTE clo_stmt;
DEALLOCATE PREPARE clo_stmt;
SET @clo_col = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'outfit_post' AND COLUMN_NAME = 'reject_reason');
SET @clo_sql = IF(@clo_col = 0, 'ALTER TABLE outfit_post ADD COLUMN reject_reason VARCHAR(255) NULL AFTER audit_status', 'SELECT 1');
PREPARE clo_stmt FROM @clo_sql;
EXECUTE clo_stmt;
DEALLOCATE PREPARE clo_stmt;
SET @clo_col = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'outfit_post' AND COLUMN_NAME = 'like_count');
SET @clo_sql = IF(@clo_col = 0, 'ALTER TABLE outfit_post ADD COLUMN like_count INT NOT NULL DEFAULT 0 AFTER status', 'SELECT 1');
PREPARE clo_stmt FROM @clo_sql;
EXECUTE clo_stmt;
DEALLOCATE PREPARE clo_stmt;
SET @clo_col = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'outfit_post' AND COLUMN_NAME = 'updated_at');
SET @clo_sql = IF(@clo_col = 0, 'ALTER TABLE outfit_post ADD COLUMN updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP AFTER created_at', 'SELECT 1');
PREPARE clo_stmt FROM @clo_sql;
EXECUTE clo_stmt;
DEALLOCATE PREPARE clo_stmt;

-- ============================================================
-- 新增方向第三批：玩法层（2026-11-20）
-- 仅 CREATE TABLE IF NOT EXISTS 追加；唯一例外为零数据预留表
-- challenge_activity 的幂等补列。audit_record 继续复用既有结构。
-- 裁决：只有规则引擎客观分进榜；社区点赞/投票只做展示排序；
--       数字收藏只是既有 wishlist/衣橱之上的徽章/图鉴包装层。
-- ============================================================
CREATE TABLE IF NOT EXISTS outfit_score (
    id              BIGINT       NOT NULL AUTO_INCREMENT,
    outfit_id       BIGINT       NOT NULL COMMENT 'wardrobe_outfit.id',
    user_id         BIGINT       NOT NULL COMMENT '搭配作者',
    total_score     INT          NOT NULL COMMENT '三维加权客观分 0-100',
    dimension_scores TEXT        NOT NULL COMMENT 'JSON：{STYLE:{score,weight,reasons},COLOR:...,OCCASION:...}',
    suggestions     TEXT                  DEFAULT NULL COMMENT 'JSON：扣分原因与改进建议数组',
    scored_at       TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_outfit_score_outfit (outfit_id),
    KEY idx_outfit_score_rank (total_score DESC, scored_at),
    KEY idx_outfit_score_user (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '搭配客观评分（同一搭配覆盖更新）';

CREATE TABLE IF NOT EXISTS challenge_attempt (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    challenge_id BIGINT       NOT NULL,
    user_id      BIGINT       NOT NULL,
    clothing_ids TEXT         NOT NULL COMMENT 'JSON：提交时选中的衣橱衣物ID',
    total_score  INT          NOT NULL COMMENT '按 attr_requirements 计算的客观分',
    passed       TINYINT(1)   NOT NULL DEFAULT 0,
    result       TEXT                  DEFAULT NULL COMMENT 'JSON：维度分/建议/要求校验',
    attempted_at TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_attempt_challenge_user (challenge_id, user_id, total_score),
    KEY idx_attempt_user (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '挑战尝试（同挑战可多次，取最高分）';

CREATE TABLE IF NOT EXISTS badge_definition (
    code          VARCHAR(40)  NOT NULL COMMENT '徽章码',
    name          VARCHAR(60)  NOT NULL,
    description   VARCHAR(255)          DEFAULT NULL,
    icon_key      VARCHAR(40)           DEFAULT NULL COMMENT '前端图标键，不存图片',
    criteria_type VARCHAR(20)  NOT NULL COMMENT 'CHALLENGE/RANKING/COLLECTION/WARDROBE',
    criteria_value INT         NOT NULL DEFAULT 0 COMMENT '里程碑阈值',
    PRIMARY KEY (code),
    KEY idx_badge_criteria (criteria_type)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '徽章图鉴定义';

CREATE TABLE IF NOT EXISTS user_badge (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    user_id    BIGINT       NOT NULL,
    badge_code VARCHAR(40)  NOT NULL,
    source     VARCHAR(20)  NOT NULL COMMENT 'CHALLENGE/RANKING/COLLECTION/WARDROBE',
    granted_at TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_badge (user_id, badge_code),
    KEY idx_user_badge_code (badge_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '用户已获徽章（幂等去重）';

-- 零数据预留表 challenge_activity 补列（幂等，不影响其余在用表）
SET @clo_col = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'challenge_activity' AND COLUMN_NAME = 'description');
SET @clo_sql = IF(@clo_col = 0, 'ALTER TABLE challenge_activity ADD COLUMN description VARCHAR(500) NULL AFTER rule', 'SELECT 1');
PREPARE clo_stmt FROM @clo_sql;
EXECUTE clo_stmt;
DEALLOCATE PREPARE clo_stmt;
SET @clo_col = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'challenge_activity' AND COLUMN_NAME = 'attr_requirements');
SET @clo_sql = IF(@clo_col = 0, 'ALTER TABLE challenge_activity ADD COLUMN attr_requirements TEXT NULL AFTER description', 'SELECT 1');
PREPARE clo_stmt FROM @clo_sql;
EXECUTE clo_stmt;
DEALLOCATE PREPARE clo_stmt;
SET @clo_col = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'challenge_activity' AND COLUMN_NAME = 'badge_code');
SET @clo_sql = IF(@clo_col = 0, 'ALTER TABLE challenge_activity ADD COLUMN badge_code VARCHAR(40) NULL AFTER attr_requirements', 'SELECT 1');
PREPARE clo_stmt FROM @clo_sql;
EXECUTE clo_stmt;
DEALLOCATE PREPARE clo_stmt;
SET @clo_col = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'challenge_activity' AND COLUMN_NAME = 'difficulty');
SET @clo_sql = IF(@clo_col = 0, 'ALTER TABLE challenge_activity ADD COLUMN difficulty VARCHAR(20) NOT NULL DEFAULT ''NORMAL'' AFTER badge_code', 'SELECT 1');
PREPARE clo_stmt FROM @clo_sql;
EXECUTE clo_stmt;
DEALLOCATE PREPARE clo_stmt;

-- ============================================================
-- 退款修复：refund_request 幂等补列 prev_status（R-01 / R-06）
-- 已有库只改 CREATE TABLE 定义不会生效，故沿用本文件既有的
-- information_schema + 动态 SQL 模式；重复启动不会重复 ADD COLUMN。
-- ============================================================
SET @clo_col = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'refund_request' AND COLUMN_NAME = 'prev_status');
SET @clo_sql = IF(@clo_col = 0, 'ALTER TABLE refund_request ADD COLUMN prev_status VARCHAR(30) NULL AFTER status', 'SELECT 1');
PREPARE clo_stmt FROM @clo_sql;
EXECUTE clo_stmt;
DEALLOCATE PREPARE clo_stmt;

-- ============================================================
-- AI 顾问：product 材质字段 + 演示商品材质补种（幂等，每次启动执行）
-- 老库 CREATE TABLE 定义不生效，故用 information_schema + 动态 SQL 补列；
-- UPDATE 只填 material IS NULL 的行，不覆盖商家后续录入的材质。
-- ============================================================SET @clo_col = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'product' AND COLUMN_NAME = 'material');
SET @clo_sql = IF(@clo_col = 0, 'ALTER TABLE product ADD COLUMN material VARCHAR(64) NULL AFTER description', 'SELECT 1');
PREPARE clo_stmt FROM @clo_sql;
EXECUTE clo_stmt;
DEALLOCATE PREPARE clo_stmt;

UPDATE product SET material = CASE name
    WHEN '碎花连衣裙' THEN '雪纺'
    WHEN '黑色修身西装外套' THEN '聚酯纤维混纺'
    WHEN '复古格纹衬衫' THEN '纯棉'
    WHEN '基础纯棉白T' THEN '精梳纯棉'
    WHEN '黑色直筒西裤' THEN '聚酯纤维'
    WHEN '米色阔腿裤' THEN '棉麻混纺'
    WHEN '深蓝直筒牛仔裤' THEN '纯棉牛仔'
    WHEN '灰格纹半身裙' THEN '毛呢混纺'
    WHEN '卡其工装长裤' THEN '斜纹纯棉'
    WHEN '黑色呢子大衣' THEN '羊毛混纺'
    WHEN '白色小白鞋' THEN '头层牛皮'
    WHEN '黑色腋下包' THEN '小牛皮'
    WHEN '米白托特包' THEN '加厚帆布'
    WHEN '棕色复古手提包' THEN 'PU 皮革'
    WHEN '金色细链项链' THEN '18K 镀金合金'
    WHEN '珍珠耳饰' THEN '仿珍珠/合金'
    WHEN '酒红真丝丝巾' THEN '桑蚕丝'
    ELSE material END
WHERE material IS NULL
  AND name IN ('碎花连衣裙', '黑色修身西装外套', '复古格纹衬衫', '基础纯棉白T',
               '黑色直筒西裤', '米色阔腿裤', '深蓝直筒牛仔裤', '灰格纹半身裙',
               '卡其工装长裤', '黑色呢子大衣', '白色小白鞋', '黑色腋下包',
               '米白托特包', '棕色复古手提包', '金色细链项链', '珍珠耳饰', '酒红真丝丝巾');

-- ============================================================
-- 生产级重构：幂等记录表 + user.token_version + 高频查询复合索引
-- 全部幂等：CREATE TABLE IF NOT EXISTS / information_schema + 动态 SQL。
-- 老库执行本文件即可补齐，不动任何既有数据，不 DROP 表。
-- ============================================================

-- ---------- 幂等记录（同一 Idempotency-Key 的写操作只执行一次） ----------
CREATE TABLE IF NOT EXISTS idempotency_record (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    scope         VARCHAR(128) NOT NULL COMMENT 'u:{userId} 或 ip:{ip}',
    idem_key      VARCHAR(128) NOT NULL COMMENT '客户端提交的 Idempotency-Key',
    endpoint      VARCHAR(160) NOT NULL COMMENT '首次执行的接口路径',
    status        INT          NOT NULL DEFAULT 200,
    response_body MEDIUMTEXT            COMMENT '首次执行的响应体（JSON 原文）',
    created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_idem (scope, idem_key),
    KEY idx_idem_created (created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '写操作幂等记录表';

-- ---------- user.token_version：登出后旧令牌立即失效 ----------
SET @clo_col = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user' AND COLUMN_NAME = 'token_version');
SET @clo_sql = IF(@clo_col = 0, 'ALTER TABLE `user` ADD COLUMN token_version INT NOT NULL DEFAULT 0 AFTER status', 'SELECT 1');
PREPARE clo_stmt FROM @clo_sql;
EXECUTE clo_stmt;
DEALLOCATE PREPARE clo_stmt;

-- ---------- 高频查询复合索引（幂等补索引，重复启动不会重复 ADD INDEX） ----------
-- 商品列表：status + 排序(sales,id)
SET @clo_idx = (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'product' AND INDEX_NAME = 'idx_product_status_sales');
SET @clo_sql = IF(@clo_idx = 0, 'ALTER TABLE product ADD INDEX idx_product_status_sales (status, sales DESC, id DESC)', 'SELECT 1');
PREPARE clo_stmt FROM @clo_sql;
EXECUTE clo_stmt;
DEALLOCATE PREPARE clo_stmt;
-- 商品列表：category + 排序(sales,id)
SET @clo_idx = (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'product' AND INDEX_NAME = 'idx_product_category_sales');
SET @clo_sql = IF(@clo_idx = 0, 'ALTER TABLE product ADD INDEX idx_product_category_sales (category, sales DESC, id DESC)', 'SELECT 1');
PREPARE clo_stmt FROM @clo_sql;
EXECUTE clo_stmt;
DEALLOCATE PREPARE clo_stmt;
-- 商品列表：商家维度 + 排序
SET @clo_idx = (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'product' AND INDEX_NAME = 'idx_product_merchant_sales');
SET @clo_sql = IF(@clo_idx = 0, 'ALTER TABLE product ADD INDEX idx_product_merchant_sales (merchant_id, sales DESC, id DESC)', 'SELECT 1');
PREPARE clo_stmt FROM @clo_sql;
EXECUTE clo_stmt;
DEALLOCATE PREPARE clo_stmt;
-- 订单：买家维度 + id 倒序分页
SET @clo_idx = (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'orders' AND INDEX_NAME = 'idx_orders_user_id');
SET @clo_sql = IF(@clo_idx = 0, 'ALTER TABLE orders ADD INDEX idx_orders_user_id (user_id, id DESC)', 'SELECT 1');
PREPARE clo_stmt FROM @clo_sql;
EXECUTE clo_stmt;
DEALLOCATE PREPARE clo_stmt;
-- 订单：商家维度 + id 倒序分页
SET @clo_idx = (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'orders' AND INDEX_NAME = 'idx_orders_merchant_id');
SET @clo_sql = IF(@clo_idx = 0, 'ALTER TABLE orders ADD INDEX idx_orders_merchant_id (merchant_id, id DESC)', 'SELECT 1');
PREPARE clo_stmt FROM @clo_sql;
EXECUTE clo_stmt;
DEALLOCATE PREPARE clo_stmt;
-- 订单：超时扫描 status + created_at
SET @clo_idx = (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'orders' AND INDEX_NAME = 'idx_orders_status_created');
SET @clo_sql = IF(@clo_idx = 0, 'ALTER TABLE orders ADD INDEX idx_orders_status_created (status, created_at)', 'SELECT 1');
PREPARE clo_stmt FROM @clo_sql;
EXECUTE clo_stmt;
DEALLOCATE PREPARE clo_stmt;
-- 通知：用户维度 + 时间倒序
SET @clo_idx = (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'notification' AND INDEX_NAME = 'idx_notif_user_created');
SET @clo_sql = IF(@clo_idx = 0, 'ALTER TABLE notification ADD INDEX idx_notif_user_created (user_id, created_at DESC, id DESC)', 'SELECT 1');
PREPARE clo_stmt FROM @clo_sql;
EXECUTE clo_stmt;
DEALLOCATE PREPARE clo_stmt;
-- 退款：买家维度 + id 倒序
SET @clo_idx = (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'refund_request' AND INDEX_NAME = 'idx_refund_user_id');
SET @clo_sql = IF(@clo_idx = 0, 'ALTER TABLE refund_request ADD INDEX idx_refund_user_id (user_id, id DESC)', 'SELECT 1');
PREPARE clo_stmt FROM @clo_sql;
EXECUTE clo_stmt;
DEALLOCATE PREPARE clo_stmt;
-- 退款：订单维度 + 状态
SET @clo_idx = (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'refund_request' AND INDEX_NAME = 'idx_refund_order_status');
SET @clo_sql = IF(@clo_idx = 0, 'ALTER TABLE refund_request ADD INDEX idx_refund_order_status (order_id, status)', 'SELECT 1');
PREPARE clo_stmt FROM @clo_sql;
EXECUTE clo_stmt;
DEALLOCATE PREPARE clo_stmt;
-- SKU：商品维度 + 启用标记
SET @clo_idx = (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'product_sku' AND INDEX_NAME = 'idx_sku_product_enabled');
SET @clo_sql = IF(@clo_idx = 0, 'ALTER TABLE product_sku ADD INDEX idx_sku_product_enabled (product_id, enabled)', 'SELECT 1');
PREPARE clo_stmt FROM @clo_sql;
EXECUTE clo_stmt;
DEALLOCATE PREPARE clo_stmt;
-- 社区内容流：分区 + 审核 + 热度
SET @clo_idx = (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'outfit_post' AND INDEX_NAME = 'idx_post_zone_audit_hot');
SET @clo_sql = IF(@clo_idx = 0, 'ALTER TABLE outfit_post ADD INDEX idx_post_zone_audit_hot (zone_id, audit_status, like_count DESC)', 'SELECT 1');
PREPARE clo_stmt FROM @clo_sql;
EXECUTE clo_stmt;
DEALLOCATE PREPARE clo_stmt;

-- ============================================================
-- 平台能力补齐（2026-11-27）：搜索筛选之外的运营/履约/客服/报表
-- 全部 CREATE TABLE IF NOT EXISTS，老库执行不会覆盖既有数据。
-- ============================================================

-- 商品定时上架任务
CREATE TABLE IF NOT EXISTS product_schedule (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    product_id  BIGINT      NOT NULL,
    merchant_id BIGINT      NOT NULL,
    publish_at  TIMESTAMP   NOT NULL COMMENT '计划上架时间',
    status      VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/DONE/CANCELLED',
    created_at  TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_schedule_due (status, publish_at),
    KEY idx_schedule_product (product_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '商品定时上架任务';

-- 营销活动：优惠券 / 满减 / 折扣 / 秒杀 / 拼团（本地规则，不接三方）
CREATE TABLE IF NOT EXISTS marketing_campaign (
    id           BIGINT         NOT NULL AUTO_INCREMENT,
    merchant_id  BIGINT         NOT NULL,
    product_id   BIGINT                  DEFAULT NULL COMMENT '限定商品，NULL 表示全店',
    name         VARCHAR(80)    NOT NULL,
    type         VARCHAR(20)    NOT NULL COMMENT 'COUPON/FULL_REDUCTION/DISCOUNT/FLASH_SALE/GROUP_BUY',
    discount     DECIMAL(10,2)  NOT NULL DEFAULT 0 COMMENT '立减金额或秒杀价，DISCOUNT 类型用 discount_rate 百分比',
    discount_rate DECIMAL(5,2)           DEFAULT NULL COMMENT '折扣率：85 表示 8.5 折',
    threshold    DECIMAL(10,2)  NOT NULL DEFAULT 0 COMMENT '满减门槛',
    group_size   INT            NOT NULL DEFAULT 2 COMMENT '拼团人数门槛',
    start_at     TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    end_at       TIMESTAMP      NOT NULL,
    status       VARCHAR(20)    NOT NULL DEFAULT 'ENABLED' COMMENT 'ENABLED/DISABLED',
    created_at   TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_campaign_active (status, start_at, end_at),
    KEY idx_campaign_merchant (merchant_id, status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '营销活动表';

-- 优惠券领取与核销
CREATE TABLE IF NOT EXISTS user_coupon (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    user_id     BIGINT      NOT NULL,
    campaign_id BIGINT      NOT NULL,
    status      VARCHAR(20) NOT NULL DEFAULT 'UNUSED' COMMENT 'UNUSED/USED/EXPIRED',
    claimed_at  TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    used_at     TIMESTAMP            DEFAULT NULL,
    order_id    BIGINT               DEFAULT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_campaign_coupon (user_id, campaign_id),
    KEY idx_coupon_user_status (user_id, status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '用户优惠券';

-- 订单优惠明细
CREATE TABLE IF NOT EXISTS order_promotion (
    id           BIGINT        NOT NULL AUTO_INCREMENT,
    order_id     BIGINT        NOT NULL,
    campaign_id  BIGINT                 DEFAULT NULL,
    coupon_id    BIGINT                 DEFAULT NULL,
    promo_type   VARCHAR(20)   NOT NULL,
    promo_name   VARCHAR(80)   NOT NULL,
    discount     DECIMAL(10,2) NOT NULL DEFAULT 0,
    created_at   TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_order_promotion (order_id),
    KEY idx_order_promo_campaign (campaign_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '订单优惠明细';

-- 物流轨迹：商家可补录节点，买家订单详情展示时间线
CREATE TABLE IF NOT EXISTS logistics_trace (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    order_id    BIGINT      NOT NULL,
    merchant_id BIGINT      NOT NULL,
    trace_time  TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    location    VARCHAR(100)         DEFAULT NULL,
    description VARCHAR(255) NOT NULL,
    created_by  BIGINT               DEFAULT NULL,
    created_at  TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_trace_order (order_id, trace_time)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '物流轨迹节点';

-- 商品问答（问大家）
CREATE TABLE IF NOT EXISTS product_question (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    product_id BIGINT       NOT NULL,
    user_id    BIGINT       NOT NULL,
    merchant_id BIGINT      NOT NULL,
    question   VARCHAR(300) NOT NULL,
    status     VARCHAR(20)  NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN/ANSWERED/CLOSED',
    created_at TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_question_product (product_id, status, created_at DESC)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '商品问答-提问';

CREATE TABLE IF NOT EXISTS product_answer (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    question_id BIGINT       NOT NULL,
    merchant_id BIGINT       NOT NULL,
    content     VARCHAR(500) NOT NULL,
    created_at  TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_answer_question (question_id),
    KEY idx_answer_merchant (merchant_id, created_at DESC)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '商品问答-商家回答';

-- 客服工单
CREATE TABLE IF NOT EXISTS support_ticket (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    ticket_no   VARCHAR(40)  NOT NULL,
    user_id     BIGINT       NOT NULL,
    merchant_id BIGINT                DEFAULT NULL COMMENT 'NULL 表示平台客服',
    subject     VARCHAR(120) NOT NULL,
    content     VARCHAR(1000) NOT NULL,
    status      VARCHAR(20)  NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN/REPLIED/CLOSED',
    created_at  TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_ticket_no (ticket_no),
    KEY idx_ticket_user (user_id, created_at DESC),
    KEY idx_ticket_merchant (merchant_id, status, created_at DESC)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '客服工单';

CREATE TABLE IF NOT EXISTS support_ticket_reply (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    ticket_id  BIGINT       NOT NULL,
    user_id    BIGINT       NOT NULL,
    role       VARCHAR(20)  NOT NULL COMMENT 'USER/MERCHANT/ADMIN',
    content    VARCHAR(1000) NOT NULL,
    created_at TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_ticket_reply (ticket_id, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '客服工单回复';

-- ============================================================
-- 买家秀升级（2026-11-27）：评价视频 + 用户头像，幂等补列
-- 服饰类评价展示「头像 + 昵称 + 身高 + 体重」，鞋/包/配饰不展示身材。
-- ============================================================
SET @clo_col = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'order_review' AND COLUMN_NAME = 'videos');
SET @clo_sql = IF(@clo_col = 0, 'ALTER TABLE order_review ADD COLUMN videos VARCHAR(1000) NULL AFTER images', 'SELECT 1');
PREPARE clo_stmt FROM @clo_sql;
EXECUTE clo_stmt;
DEALLOCATE PREPARE clo_stmt;

SET @clo_col = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user' AND COLUMN_NAME = 'avatar_url');
SET @clo_sql = IF(@clo_col = 0, 'ALTER TABLE `user` ADD COLUMN avatar_url VARCHAR(255) NULL AFTER nickname', 'SELECT 1');
PREPARE clo_stmt FROM @clo_sql;
EXECUTE clo_stmt;
DEALLOCATE PREPARE clo_stmt;

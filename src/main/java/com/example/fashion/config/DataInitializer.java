package com.example.fashion.config;

import com.example.fashion.admin.domain.ColorHarmony;
import com.example.fashion.admin.repository.AppConfigMapper;
import com.example.fashion.admin.repository.ColorHarmonyMapper;
import com.example.fashion.merchant.domain.Merchant;
import com.example.fashion.merchant.domain.Shop;
import com.example.fashion.merchant.repository.MerchantMapper;
import com.example.fashion.merchant.repository.ShopMapper;
import com.example.fashion.order.domain.Order;
import com.example.fashion.order.domain.OrderItem;
import com.example.fashion.order.domain.OrderStatus;
import com.example.fashion.order.repository.OrderMapper;
import com.example.fashion.product.domain.Category;
import com.example.fashion.product.domain.Product;
import com.example.fashion.product.domain.ProductSku;
import com.example.fashion.product.domain.SizeSpec;
import com.example.fashion.product.domain.Tag;
import com.example.fashion.product.repository.ProductMapper;
import com.example.fashion.product.repository.ProductSkuMapper;
import com.example.fashion.product.repository.SizeSpecMapper;
import com.example.fashion.product.repository.TagMapper;
import com.example.fashion.recommend.service.RecommendParams;
import com.example.fashion.user.domain.BodyProfile;
import com.example.fashion.user.domain.User;
import com.example.fashion.user.repository.BodyProfileMapper;
import com.example.fashion.user.repository.UserMapper;
import com.example.fashion.wardrobe.domain.WardrobeItem;
import com.example.fashion.wardrobe.domain.WardrobeOutfit;
import com.example.fashion.wardrobe.domain.WardrobeRoom;
import com.example.fashion.wardrobe.repository.WardrobeItemMapper;
import com.example.fashion.wardrobe.repository.WardrobeOutfitMapper;
import com.example.fashion.wardrobe.repository.WardrobeRoomMapper;
import com.example.fashion.wardrobe.repository.WishlistMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 首次启动初始化演示数据：标签字典、颜色协调矩阵、推荐参数、三端账号（含一条待审入驻申请）、
 * 7 品类商品与尺码规格、以及按新模型重建的演示衣橱（场景分组 + 衣物 + 搭配）。
 * 仅在 user 表为空时执行，重复启动不会污染数据。
 */
@Component
@org.springframework.core.annotation.Order(1)
public class DataInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    private final UserMapper userMapper;
    private final MerchantMapper merchantMapper;
    private final ShopMapper shopMapper;
    private final TagMapper tagMapper;
    private final ProductMapper productMapper;
    private final ProductSkuMapper skuMapper;
    private final SizeSpecMapper sizeSpecMapper;
    private final ColorHarmonyMapper colorHarmonyMapper;
    private final AppConfigMapper configMapper;
    private final BodyProfileMapper bodyProfileMapper;
    private final WardrobeRoomMapper roomMapper;
    private final WardrobeItemMapper itemMapper;
    private final WardrobeOutfitMapper outfitMapper;
    private final WishlistMapper wishlistMapper;
    private final OrderMapper orderMapper;
    private final PasswordEncoder passwordEncoder;
    private final SeedImageFactory imageFactory;
    private final AppProperties props;

    private static final Map<String, String> SEED_MATERIALS = Map.ofEntries(
            Map.entry("碎花连衣裙", "雪纺"),
            Map.entry("黑色修身西装外套", "聚酯纤维混纺"),
            Map.entry("复古格纹衬衫", "纯棉"),
            Map.entry("基础纯棉白T", "精梳纯棉"),
            Map.entry("黑色直筒西裤", "聚酯纤维"),
            Map.entry("米色阔腿裤", "棉麻混纺"),
            Map.entry("深蓝直筒牛仔裤", "纯棉牛仔"),
            Map.entry("灰格纹半身裙", "毛呢混纺"),
            Map.entry("卡其工装长裤", "斜纹纯棉"),
            Map.entry("黑色呢子大衣", "羊毛混纺"),
            Map.entry("白色小白鞋", "头层牛皮"),
            Map.entry("黑色腋下包", "小牛皮"),
            Map.entry("米白托特包", "加厚帆布"),
            Map.entry("棕色复古手提包", "PU 皮革"),
            Map.entry("金色细链项链", "18K 镀金合金"),
            Map.entry("珍珠耳饰", "仿珍珠/合金"),
            Map.entry("酒红真丝丝巾", "桑蚕丝"));

    private final Map<String, Long> tagIds = new LinkedHashMap<>();
    private final Map<String, Long> productIds = new LinkedHashMap<>();
    private final Map<String, Long> itemIds = new LinkedHashMap<>();
    private Long merchantId;
    private Long shopId;
    private Long user1Id;

    public DataInitializer(UserMapper userMapper, MerchantMapper merchantMapper, ShopMapper shopMapper,
                           TagMapper tagMapper, ProductMapper productMapper, ProductSkuMapper skuMapper,
                           SizeSpecMapper sizeSpecMapper, ColorHarmonyMapper colorHarmonyMapper,
                           AppConfigMapper configMapper, BodyProfileMapper bodyProfileMapper,
                           WardrobeRoomMapper roomMapper, WardrobeItemMapper itemMapper,
                           WardrobeOutfitMapper outfitMapper, WishlistMapper wishlistMapper,
                           OrderMapper orderMapper, PasswordEncoder passwordEncoder,
                           SeedImageFactory imageFactory, AppProperties props) {
        this.userMapper = userMapper;
        this.merchantMapper = merchantMapper;
        this.shopMapper = shopMapper;
        this.tagMapper = tagMapper;
        this.productMapper = productMapper;
        this.skuMapper = skuMapper;
        this.sizeSpecMapper = sizeSpecMapper;
        this.colorHarmonyMapper = colorHarmonyMapper;
        this.configMapper = configMapper;
        this.bodyProfileMapper = bodyProfileMapper;
        this.roomMapper = roomMapper;
        this.itemMapper = itemMapper;
        this.outfitMapper = outfitMapper;
        this.wishlistMapper = wishlistMapper;
        this.orderMapper = orderMapper;
        this.passwordEncoder = passwordEncoder;
        this.imageFactory = imageFactory;
        this.props = props;
    }

    @Override
    @Transactional
    public void run(String... args) {
        // 徽章阈值是运行参数，老库也必须补默认值；仅缺项播种，不覆盖已配置值
        seedCreatorConfig();
        if (userMapper.countAll() > 0) {
            log.info("seed_skipped reason=users_exist");
            return;
        }
        log.info("seed_start");
        seedTags();
        seedColorHarmony();
        seedConfig();
        seedAccounts();
        seedProducts();
        seedOutOfStockSku();
        seedDemoWardrobe();
        log.info("seed_done products={} tags={} wardrobeItems={}", productIds.size(), tagIds.size(), itemIds.size());
    }

    /* ---------------- 标签字典 ---------------- */

    private void seedTags() {
        String[][] styles = {
                {"极简", "minimal"}, {"通勤", "commute"}, {"甜美", "sweet"},
                {"复古", "retro"}, {"街头", "street"}, {"亮眼穿搭", "statement"}};
        for (int i = 0; i < styles.length; i++) {
            addTag("STYLE", styles[i][0], styles[i][1], i + 1);
        }
        String[][] seasons = {{"春", "SPRING"}, {"夏", "SUMMER"}, {"秋", "AUTUMN"}, {"冬", "WINTER"}, {"四季", "ALL"}};
        for (int i = 0; i < seasons.length; i++) {
            addTag("SEASON", seasons[i][0], seasons[i][1], i + 1);
        }
        String[][] colors = {
                {"黑色", "black"}, {"白色", "white"}, {"米色", "beige"}, {"藏蓝", "navy"}, {"灰色", "gray"},
                {"棕色", "brown"}, {"卡其", "khaki"}, {"红色", "red"}, {"粉色", "pink"}, {"蓝色", "blue"}, {"绿色", "green"}};
        for (int i = 0; i < colors.length; i++) {
            addTag("COLOR", colors[i][0], colors[i][1], i + 1);
        }
    }

    private void addTag(String type, String name, String code, int sortNo) {
        Tag tag = new Tag();
        tag.setType(type);
        tag.setName(name);
        tag.setCode(code);
        tag.setSortNo(sortNo);
        tagMapper.insert(tag);
        tagIds.put(code, tag.getId());
    }

    /* ---------------- 颜色协调矩阵 ---------------- */

    private void seedColorHarmony() {
        String[][] pairs = {
                {"black", "white", "95", "经典黑白"},
                {"black", "beige", "90", "冷黑撞暖米"},
                {"black", "gray", "88", "同色系层次"},
                {"black", "red", "82", "黑红强对比"},
                {"black", "navy", "78", "深色顺色"},
                {"black", "pink", "74", "甜酷平衡"},
                {"black", "blue", "70", "冷调叠穿"},
                {"black", "khaki", "72", "中性硬朗"},
                {"black", "brown", "80", "大地色收口"},
                {"black", "green", "68", "复古冷调"},
                {"white", "beige", "94", "奶油感"},
                {"white", "navy", "88", "清爽通勤"},
                {"white", "gray", "90", "极简灰白"},
                {"white", "blue", "86", "海风感"},
                {"white", "khaki", "84", "休闲基础"},
                {"white", "pink", "88", "柔和甜系"},
                {"white", "brown", "80", "温柔层次"},
                {"white", "red", "84", "点睛提亮"},
                {"white", "green", "78", "自然清爽"},
                {"beige", "navy", "90", "高级撞色"},
                {"beige", "brown", "92", "同族大地色"},
                {"beige", "khaki", "86", "低饱和叠穿"},
                {"beige", "pink", "84", "奶油甜调"},
                {"beige", "green", "80", "森系配色"},
                {"navy", "brown", "84", "沉稳复古"},
                {"navy", "gray", "82", "冷调通勤"},
                {"navy", "red", "78", "学院感"},
                {"gray", "pink", "80", "雾面粉灰"},
                {"gray", "blue", "84", "冷色层次"},
                {"khaki", "brown", "88", "户外大地色"}};
        for (String[] p : pairs) {
            ColorHarmony h = new ColorHarmony();
            h.setColorA(p[0]);
            h.setColorB(p[1]);
            h.setHarmonyScore(Integer.parseInt(p[2]));
            h.setRemark(p[3]);
            colorHarmonyMapper.insert(h);
        }
    }

    /* ---------------- 推荐参数 ---------------- */

    private void seedConfig() {
        configMapper.upsert(RecommendParams.K_TIGHT, "3.0", "尺码偏紧容差(cm)：超出上界多少内仍算偏紧");
        configMapper.upsert(RecommendParams.K_LOOSE, "8.0", "尺码偏松容差(cm)：低于下界多少内仍算偏松");
        configMapper.upsert(RecommendParams.K_W_CHEST, "0.35", "胸围权重");
        configMapper.upsert(RecommendParams.K_W_WAIST, "0.30", "腰围权重");
        configMapper.upsert(RecommendParams.K_W_HIP, "0.25", "臀围权重");
        configMapper.upsert(RecommendParams.K_W_SHOULDER, "0.10", "肩宽权重");
        configMapper.upsert(RecommendParams.K_BONUS, "8.0", "偏好加权最大增减分");
        configMapper.upsert("merchant_stock_warn_threshold", "5", "商家端库存预警阈值（低于该值高亮）");
        // ---- 细致化全量 6 项新增配置（统一 DDL 收口清单：02/03/04/05）----
        configMapper.upsert("review_auto_approve", "true", "评价先显后审开关；false=先审后显");
        configMapper.upsert("community_auto_approve", "true", "社区帖子先显后审开关；false=新帖先审后显");
        configMapper.upsert("similar_height_tol", "5", "相似买家身高容差 cm");
        configMapper.upsert("similar_weight_tol", "5", "相似买家体重容差 kg");
        configMapper.upsert("similar_min_sample", "10", "身材相似参考最小样本量（用户拍板≥10）");
        configMapper.upsert("order_pay_timeout_minutes", "30", "未支付订单超时取消时长（分钟）");
        configMapper.upsert("cart_discount_rules",
                "[{threshold:200,discount:20},{threshold:500,discount:60}]", "购物车满减梯度，取最高满足档");
    }

    /** 种草姬阈值：仅缺项时补默认值，不覆盖后台/QA 已改配置 */
    private void seedCreatorConfig() {
        if (configMapper.findValue("creator_badge_min_posts") == null) {
            configMapper.upsert("creator_badge_min_posts", "3", "种草姬徽章：已过审公开帖子数门槛（满足其一即发）");
        }
        if (configMapper.findValue("creator_badge_min_likes") == null) {
            configMapper.upsert("creator_badge_min_likes", "20", "种草姬徽章：累计获赞门槛（满足其一即发）");
        }
    }

    /* ---------------- 账号 / 商家 ---------------- */

    private void seedAccounts() {
        createUser("admin", "123456", "管理员", "13800000000", "ADMIN");
        user1Id = createUser("user1", "123456", "林小满", "13800000001", "USER");
        Long user2Id = createUser("user2", "123456", "苏禾", "13800000002", "USER");

        // 已通过审核的商家（含入驻字段）
        Long merchantUserId = createUser("merchant1", "123456", "云裳工作室", "13900000000", "MERCHANT");
        Merchant merchant = new Merchant();
        merchant.setUserId(merchantUserId);
        merchant.setMerchantName("云裳工作室");
        merchant.setContact("云裳");
        merchant.setContactPhone("13900000000");
        merchant.setMainCategory("MULTI");
        merchant.setBusinessLicense("91440300MA5DEMO01X");
        merchant.setStatus(Merchant.STATUS_APPROVED);
        merchant.setAppliedAt(LocalDateTime.now().minusDays(30));
        merchant.setAuditedAt(LocalDateTime.now().minusDays(29));
        merchantMapper.insert(merchant);
        merchantId = merchant.getId();

        Shop shop = new Shop();
        shop.setMerchantId(merchantId);
        shop.setShopName("云裳衣橱");
        shop.setDescription("为通勤与日常准备的极简衣橱，重视面料与版型。");
        shop.setStatus("OPEN");
        shopMapper.insert(shop);
        shopId = shop.getId();

        // 待审核的入驻申请（供管理后台"商家审核"面板演示）
        Merchant application = new Merchant();
        application.setUserId(user2Id);
        application.setMerchantName("苏禾手作");
        application.setContact("苏禾");
        application.setContactPhone("13800000002");
        application.setMainCategory("ACCESSORY");
        application.setBusinessLicense("91440300MA5DEMO02Y");
        application.setStatus(Merchant.STATUS_PENDING);
        application.setAppliedAt(LocalDateTime.now().minusDays(2));
        merchantMapper.insert(application);

        Shop applyShop = new Shop();
        applyShop.setMerchantId(application.getId());
        applyShop.setShopName("苏禾手作饰品");
        applyShop.setDescription("手工饰品与小众配饰，主打温柔通勤风。");
        applyShop.setStatus("PENDING");
        shopMapper.insert(applyShop);

        BodyProfile profile = new BodyProfile();
        profile.setUserId(user1Id);
        profile.setHeight(new BigDecimal("165"));
        profile.setWeight(new BigDecimal("52"));
        profile.setBust(new BigDecimal("86"));
        profile.setWaist(new BigDecimal("66"));
        profile.setHip(new BigDecimal("90"));
        profile.setShoulder(new BigDecimal("37"));
        profile.setBodyType("HOURGLASS");
        profile.setFitPreference("FIT");
        bodyProfileMapper.insert(profile);
    }

    private Long createUser(String username, String password, String nickname, String phone, String role) {
        User user = new User();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setNickname(nickname);
        user.setPhone(phone);
        user.setRole(role);
        user.setStatus("ENABLED");
        userMapper.insert(user);
        return user.getId();
    }

    /* ---------------- 商品（7 品类） ---------------- */

    private void seedProducts() {
        // 上装
        product("缎面法式衬衫", "垂顺缎面 · 通勤可外穿", "醋酸混纺面料，不易皱，版型微宽松，适合叠穿在西装内。",
                "299.00", "TOP", "white", "SPRING", "ref-satin-shirt", "commute", "minimal");
        product("羊毛混纺针织衫", "细腻不扎 · 秋冬打底", "50% 羊毛混纺，肩线自然，落肩版型显瘦。",
                "359.00", "TOP", "beige", "AUTUMN", "ref-wool-knit", "minimal", "commute");
        product("泡泡袖针织上衣", "柔和甜系 · 收腰显比例", "针织罗纹收腰，泡泡袖增加肩部量感，视觉收窄腰部。",
                "239.00", "TOP", "pink", "SPRING", "ref-puff-sleeve", "sweet");
        product("黑色修身西装外套", "利落肩线 · 通勤主力", "微垫肩直身剪裁，可单穿可叠搭，四季通勤都能用。",
                "469.00", "TOP", "black", "AUTUMN", "ref-black-blazer", "commute", "minimal");
        product("复古格纹衬衫", "小格纹 · 复古学院感", "纯棉磨毛格纹，宽松直筒版型，可当外套穿。",
                "269.00", "TOP", "brown", "AUTUMN", "ref-plaid-shirt", "retro");
        product("基础纯棉白T", "百搭打底 · 亲肤透气", "220g 精梳棉，微落肩，不透不塌。",
                "129.00", "TOP", "white", "SUMMER", "ref-white-tee", "minimal");
        // 下装
        product("黑色直筒西裤", "垂感直筒 · 显腿长", "高腰直筒，前中压线，垂坠感强，通勤百搭。",
                "319.00", "BOTTOM", "black", "ALL", "ref-straight-pants", "commute", "minimal");
        product("米色阔腿裤", "宽松显瘦 · 夏日清爽", "轻薄混纺，宽腿直线条，配短上衣比例更好。",
                "289.00", "BOTTOM", "beige", "SUMMER", "ref-wide-pants", "minimal");
        product("深蓝直筒牛仔裤", "硬挺有型 · 复古水洗", "12oz 牛仔，微高腰直筒，裤脚可卷。",
                "349.00", "BOTTOM", "navy", "ALL", "ref-denim", "retro", "street");
        product("灰格纹半身裙", "A字版型 · 学院通勤", "中长 A 字裙，后腰松紧，行走有摆。",
                "259.00", "BOTTOM", "gray", "AUTUMN", "ref-plaid-skirt", "commute", "retro");
        product("卡其工装长裤", "多口袋 · 街头中性", "斜纹棉布，直筒工装版型，腰侧抽绳可调。",
                "299.00", "BOTTOM", "khaki", "SPRING", "ref-cargo-pants", "street");
        // 外套（新增品类，支撑"缺外套"补齐演示）
        product("黑色呢子大衣", "羊毛呢料 · 冬季通勤", "70% 羊毛双面呢，直筒中长款，落肩袖，内可叠针织。",
                "899.00", "OUTER", "black", "WINTER", "ref-wool-coat", "commute", "minimal");
        // 连衣裙（新增品类）
        product("碎花连衣裙", "法式小碎花 · 约会首选", "轻盈雪纺，收腰 A 字裙摆，内衬不透。",
                "429.00", "DRESS", "pink", "SPRING", "ref-floral-dress", "sweet", "statement");
        // 鞋（新增品类）
        product("白色小白鞋", "简约百搭 · 通勤可穿", "头层牛皮，橡胶软底，久站不累。",
                "399.00", "SHOES", "white", "ALL", "ref-white-sneaker", "minimal", "commute");
        // 包袋
        product("黑色腋下包", "小体积 · 通勤点睛", "柔软小牛皮纹理，肩带可调，装得下手机与口红。",
                "399.00", "BAG", "black", "ALL", "ref-shoulder-bag", "minimal", "commute");
        product("米白托特包", "大容量 · 电脑可放", "加厚帆布内衬，可放 13 寸笔记本。",
                "329.00", "BAG", "white", "ALL", "ref-tote-bag", "commute");
        product("棕色复古手提包", "复古五金 · 秋冬质感", "做旧黄铜五金，焦糖棕，适合大衣与针织。",
                "459.00", "BAG", "brown", "AUTUMN", "ref-vintage-bag", "retro");
        // 配饰
        product("金色细链项链", "轻量叠戴 · 提亮颈部", "18K 镀金细链，长度可调，锁骨位置点缀。",
                "169.00", "ACCESSORY", "beige", "ALL", "ref-gold-necklace", "minimal", "commute");
        product("珍珠耳饰", "柔光珍珠 · 温柔日常", "仿珍珠耳钉，轻量不压耳，适合通勤与约会。",
                "139.00", "ACCESSORY", "white", "ALL", "ref-pearl-earring", "sweet");
        product("酒红真丝丝巾", "亮眼点缀 · 一物多戴", "桑蚕丝小方巾，可系颈间、包柄或发间。",
                "199.00", "ACCESSORY", "red", "AUTUMN", "ref-silk-scarf", "statement");
    }

    private void product(String name, String subtitle, String description, String price, String category,
                         String color, String season, String slug, String... tagCodes) {
        Product p = new Product();
        p.setMerchantId(merchantId);
        p.setShopId(shopId);
        p.setName(name);
        p.setSubtitle(subtitle);
        p.setDescription(description);
        p.setMaterial(SEED_MATERIALS.get(name));
        p.setPrice(new BigDecimal(price));
        p.setCategory(category);
        p.setColorCode(color);
        p.setSeason(season);
        p.setStatus("ON_SALE");
        p.setCoverUrl(imageFactory.write(Paths.get(props.getUploadDir()), slug, category, color));
        p.setSales(20 + slug.hashCode() % 180);
        productMapper.insert(p);
        productIds.put(slug, p.getId());

        for (String code : tagCodes) {
            Long tagId = tagIds.get(code);
            if (tagId != null) {
                tagMapper.bindProductTag(p.getId(), tagId);
            }
        }
        Long seasonTag = tagIds.get(season);
        if (seasonTag != null) {
            tagMapper.bindProductTag(p.getId(), seasonTag);
        }
        Long colorTag = tagIds.get(color);
        if (colorTag != null) {
            tagMapper.bindProductTag(p.getId(), colorTag);
        }

        // 均码品类：包袋 / 配饰 / 鞋
        if ("BAG".equals(category) || "ACCESSORY".equals(category) || "SHOES".equals(category)) {
            createSku(p, "均码", new BigDecimal(price), 25 + Math.abs(slug.hashCode() % 20), null);
            return;
        }
        // 尺码品类：上装/外套/连衣裙用上装量体区间，下装用下装量体区间
        String[] sizes = {"S", "M", "L", "XL"};
        for (int i = 0; i < sizes.length; i++) {
            SizeSpec spec = "BOTTOM".equals(category) ? bottomSpec(i) : topSpec(i);
            createSku(p, sizes[i], new BigDecimal(price), 18 + Math.abs((slug + i).hashCode() % 30), spec);
        }
    }

    /**
     * 播种一个"缺货尺码"用于演示到货提醒（功能①）：
     * 黑色呢子大衣的 XL 码库存置 0，商家补货后即触发 RESTOCK_ALERT。
     */
    private void seedOutOfStockSku() {
        Long productId = productIds.get("ref-wool-coat");
        if (productId == null) {
            return;
        }
        for (ProductSku sku : skuMapper.findByProductId(productId)) {
            if ("XL".equals(sku.getSizeLabel())) {
                skuMapper.setStock(sku.getId(), 0);
                return;
            }
        }
    }

    private void createSku(Product p, String sizeLabel, BigDecimal price, int stock, SizeSpec spec) {
        ProductSku sku = new ProductSku();
        sku.setProductId(p.getId());
        sku.setSkuCode("P" + p.getId() + "-" + sizeLabel);
        sku.setSizeLabel(sizeLabel);
        sku.setPrice(price);
        sku.setStock(stock);
        skuMapper.insert(sku);
        if (spec != null) {
            spec.setSkuId(sku.getId());
            sizeSpecMapper.insert(spec);
        }
    }

    /** 上装尺码区间（cm）：胸围 / 腰围 / 臀围 / 肩宽 / 衣长 */
    private SizeSpec topSpec(int idx) {
        SizeSpec s = new SizeSpec();
        s.setChestMin(bd(82 + idx * 4));
        s.setChestMax(bd(86 + idx * 4));
        s.setWaistMin(bd(66 + idx * 4));
        s.setWaistMax(bd(70 + idx * 4));
        s.setHipMin(bd(88 + idx * 4));
        s.setHipMax(bd(92 + idx * 4));
        s.setShoulderMin(bd(36 + idx));
        s.setShoulderMax(bd(37 + idx));
        s.setLengthMin(bd(58 + idx));
        s.setLengthMax(bd(60 + idx));
        return s;
    }

    /** 下装尺码区间（cm）：腰围 / 臀围 / 裤长 */
    private SizeSpec bottomSpec(int idx) {
        SizeSpec s = new SizeSpec();
        s.setWaistMin(bd(62 + idx * 4));
        s.setWaistMax(bd(66 + idx * 4));
        s.setHipMin(bd(86 + idx * 4));
        s.setHipMax(bd(90 + idx * 4));
        s.setLengthMin(bd(96 + idx * 2));
        s.setLengthMax(bd(100 + idx * 2));
        return s;
    }

    private BigDecimal bd(int v) {
        return BigDecimal.valueOf(v);
    }

    /* ---------------- 演示衣橱（场景分组 + 衣物 + 搭配） ---------------- */

    private void seedDemoWardrobe() {
        String owner = String.valueOf(user1Id);

        // ① 两个场景分组：通勤 / 约会
        WardrobeRoom commute = room(owner, "通勤", tagIds.get("commute"), 1);
        WardrobeRoom date = room(owner, "约会", tagIds.get("sweet"), 2);

        // ② 一张已完成的历史订单，其中两件衣物由订单自动入库（source=ORDER）
        Order order = new Order();
        order.setOrderNo("SEED" + System.currentTimeMillis());
        order.setUserId(user1Id);
        order.setMerchantId(merchantId);
        order.setStatus(OrderStatus.COMPLETED.name());
        order.setReceiverName("林小满");
        order.setReceiverPhone("13800000001");
        order.setReceiverAddress("上海市徐汇区示例路 88 号");
        BigDecimal shirtPrice = new BigDecimal("299.00");
        BigDecimal pantsPrice = new BigDecimal("319.00");
        order.setTotalAmount(shirtPrice.add(pantsPrice));
        orderMapper.insert(order);

        OrderItem shirtOrderItem = orderItem(order.getId(), "ref-satin-shirt", "M", shirtPrice);
        OrderItem pantsOrderItem = orderItem(order.getId(), "ref-straight-pants", "M", pantsPrice);
        orderMapper.markSeedDelivered(order.getId(), "顺丰速运", "SF202401010001");

        itemIds.put("shirt", importFromOrder(owner, shirtOrderItem, order.getId(), commute.getId()));
        itemIds.put("pants", importFromOrder(owner, pantsOrderItem, order.getId(), commute.getId()));

        // ②·2 一张待发货订单：保证商家工作台恒有一单可发货
        // （商家端「发货」入口与页面层「发货按钮存在」断言都依赖待发货状态）
        Order pending = new Order();
        pending.setOrderNo("SEEDP" + System.currentTimeMillis());
        pending.setUserId(user1Id);
        pending.setMerchantId(merchantId);
        pending.setStatus(OrderStatus.PENDING_SHIPMENT.name());
        pending.setReceiverName("林小满");
        pending.setReceiverPhone("13800000001");
        pending.setReceiverAddress("上海市徐汇区示例路 88 号");
        BigDecimal knitPrice = new BigDecimal("359.00");
        pending.setTotalAmount(knitPrice);
        orderMapper.insert(pending);
        orderItem(pending.getId(), "ref-wool-knit", "M", knitPrice);

        // ③ 手动录入的自有衣物（含 1 件无图演示色块占位、1 件已淘汰演示）
        // 入手价 / 入手日期 / 穿着次数：衣橱洞察（cost-per-wear、闲置单品）依赖这三个字段
        itemIds.put("coat", manualItem(owner, "黑色呢子大衣", "OUTER", "black", "WINTER", "THICK",
                "COMMUTE", "S", null, commute.getId(), "899.00", 200, 0));
        itemIds.put("widePants", manualItem(owner, "米色阔腿裤", "BOTTOM", "beige", "SUMMER", "THIN",
                "CASUAL", "M", productIds.get("ref-wide-pants"), date.getId(), "289.00", 60, 0));
        itemIds.put("sneaker", manualItem(owner, "白色小白鞋", "SHOES", "white", "ALL", "MEDIUM",
                "CASUAL", "均码", productIds.get("ref-white-sneaker"), null, "399.00", 30, 0));
        itemIds.put("handbag", manualItem(owner, "棕色复古手提包", "BAG", "brown", "AUTUMN", "MEDIUM",
                "DATE", "均码", productIds.get("ref-vintage-bag"), date.getId(), "459.00", 40, 0));
        itemIds.put("retiredShirt", manualItem(owner, "复古格纹衬衫（已淘汰）", "TOP", "brown", "AUTUMN",
                "MEDIUM", "CASUAL", "M", productIds.get("ref-plaid-shirt"), null, "269.00", 300, 0));
        itemMapper.updateStatusOwned(itemIds.get("retiredShirt"), "USER", owner, WardrobeItem.STATUS_RETIRED);

        // ④ 两套搭配：引用自有衣物（四区），roomId 挂场景标签
        saveOutfit(owner, "通勤基础两件套", commute.getId(), itemIds.get("shirt"), itemIds.get("pants"),
                null, "[]");
        saveOutfit(owner, "约会奶茶色", date.getId(), itemIds.get("shirt"), itemIds.get("widePants"),
                itemIds.get("handbag"), "[]");

        // ⑤ 想买收藏：商城里"我还没有的"两件
        wishlistMapper.insert("USER", owner, productIds.get("ref-floral-dress"));
        wishlistMapper.insert("USER", owner, productIds.get("ref-denim"));
    }

    private WardrobeRoom room(String owner, String name, Long styleTagId, int sortNo) {
        WardrobeRoom room = new WardrobeRoom();
        room.setOwnerType("USER");
        room.setOwnerId(owner);
        room.setRoomName(name);
        room.setStyleTagId(styleTagId);
        room.setSortNo(sortNo);
        roomMapper.insert(room);
        return room;
    }

    private OrderItem orderItem(Long orderId, String slug, String sizeLabel, BigDecimal price) {
        Long productId = productIds.get(slug);
        Product product = productMapper.findById(productId);
        List<ProductSku> skus = skuMapper.findByProductId(productId);
        ProductSku sku = skus.stream()
                .filter(s -> sizeLabel.equals(s.getSizeLabel()))
                .findFirst()
                .orElse(skus.get(0));
        OrderItem item = new OrderItem();
        item.setOrderId(orderId);
        item.setProductId(productId);
        item.setSkuId(sku.getId());
        item.setProductName(product.getName());
        item.setSizeLabel(sku.getSizeLabel());
        item.setPrice(price);
        item.setQuantity(1);
        item.setImageUrl(product.getCoverUrl());
        orderMapper.insertItem(item);
        return item;
    }

    /** 模拟"确认收货自动入库"的结果：source=ORDER，带 order_id / order_item_id */
    private Long importFromOrder(String owner, OrderItem oi, Long orderId, Long roomId) {
        Product product = productMapper.findById(oi.getProductId());
        WardrobeItem item = new WardrobeItem();
        item.setOwnerType("USER");
        item.setOwnerId(owner);
        item.setProductId(oi.getProductId());
        item.setRoomId(roomId);
        item.setOrderId(orderId);
        item.setOrderItemId(oi.getId());
        item.setName(product == null ? oi.getProductName() : product.getName());
        item.setCategory(product == null ? Category.TOP.getCode() : product.getCategory());
        item.setColorCode(product == null ? "white" : product.getColorCode());
        item.setSeason(product == null || product.getSeason() == null ? "ALL" : product.getSeason());
        item.setThickness("MEDIUM");
        item.setOccasion("COMMUTE");
        item.setImageUrl(oi.getImageUrl());
        item.setSizeLabel(oi.getSizeLabel());
        item.setSource(WardrobeItem.SOURCE_ORDER);
        item.setStatus(WardrobeItem.STATUS_ACTIVE);
        // 衣橱洞察：入手价 / 入手日期 / 穿着次数（cost-per-wear 分子）
        item.setPurchasePrice(oi.getPrice());
        item.setPurchaseDate(java.time.LocalDate.now().minusDays(40));
        item.setWearCount(0);
        itemMapper.insert(item);
        return item.getId();
    }

    private Long manualItem(String owner, String name, String category, String colorCode, String season,
                            String thickness, String occasion, String sizeLabel, Long productId, Long roomId) {
        return manualItem(owner, name, category, colorCode, season, thickness, occasion, sizeLabel, productId,
                roomId, null, null, 0);
    }

    private Long manualItem(String owner, String name, String category, String colorCode, String season,
                            String thickness, String occasion, String sizeLabel, Long productId, Long roomId,
                            String purchasePrice, Integer daysAgo, Integer wearCount) {
        WardrobeItem item = new WardrobeItem();
        item.setOwnerType("USER");
        item.setOwnerId(owner);
        item.setProductId(productId);
        item.setRoomId(roomId);
        item.setName(name);
        item.setCategory(category);
        item.setColorCode(colorCode);
        item.setSeason(season);
        item.setThickness(thickness);
        item.setOccasion(occasion);
        item.setImageUrl(productId == null ? null : productMapper.findById(productId).getCoverUrl());
        item.setSizeLabel(sizeLabel);
        item.setSource(WardrobeItem.SOURCE_MANUAL);
        item.setStatus(WardrobeItem.STATUS_ACTIVE);
        if (purchasePrice != null) {
            item.setPurchasePrice(new BigDecimal(purchasePrice));
            item.setPurchaseDate(java.time.LocalDate.now().minusDays(daysAgo == null ? 30 : daysAgo));
        }
        item.setWearCount(wearCount == null ? 0 : wearCount);
        itemMapper.insert(item);
        return item.getId();
    }

    private void saveOutfit(String owner, String name, Long roomId, Long topItemId, Long bottomItemId,
                            Long bagItemId, String accessoryJson) {
        WardrobeOutfit outfit = new WardrobeOutfit();
        outfit.setOwnerType("USER");
        outfit.setOwnerId(owner);
        outfit.setRoomId(roomId);
        outfit.setTopItemId(topItemId);
        outfit.setBottomItemId(bottomItemId);
        outfit.setBagItemId(bagItemId);
        outfit.setAccessoryItemIds(accessoryJson);
        outfit.setOutfitName(name);
        outfitMapper.insert(outfit);
    }
}

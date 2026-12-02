package com.example.fashion.merchant.service;

import com.example.fashion.admin.repository.AppConfigMapper;
import com.example.fashion.common.BizException;
import com.example.fashion.common.PageResult;
import com.example.fashion.merchant.domain.Merchant;
import com.example.fashion.merchant.domain.Shop;
import com.example.fashion.merchant.repository.MerchantMapper;
import com.example.fashion.merchant.repository.ShopMapper;
import com.example.fashion.notification.domain.NotificationEvent;
import com.example.fashion.notification.service.NotificationService;
import com.example.fashion.order.repository.OrderMapper;
import com.example.fashion.product.domain.Category;
import com.example.fashion.product.repository.ProductMapper;
import com.example.fashion.user.domain.User;
import com.example.fashion.user.repository.UserMapper;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.example.fashion.common.PageParams;

/**
 * 商家域：入驻申请（USER 自助提交）→ 平台审核（ADMIN）→ 商家工作台（MERCHANT）。
 * <p>
 * 状态机：无申请 → PENDING → APPROVED（role 升级为 MERCHANT + 建店铺）/ REJECTED（记录原因，可重提）。
 * 申请期间账号仍是 USER，可正常购物——入驻是"加一层身份"，不是"换一个身份"。
 */
@Service
public class MerchantService {

    /** 申请状态：无申请 */
    public static final String APPLY_NONE = "NONE";

    /** 主营类目：品类取自 Category 枚举（TR-2），额外允许 MULTI 多品类 */
    private static final List<String> MAIN_CATEGORIES = buildMainCategories();
    private static final String CONFIG_STOCK_WARN = "merchant_stock_warn_threshold";
    private static final int DEFAULT_STOCK_WARN = 5;

    private final MerchantMapper merchantMapper;
    private final ShopMapper shopMapper;
    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final OrderMapper orderMapper;
    private final ProductMapper productMapper;
    private final AppConfigMapper configMapper;
    private final NotificationService notificationService;

    public MerchantService(MerchantMapper merchantMapper, ShopMapper shopMapper,
                           UserMapper userMapper, PasswordEncoder passwordEncoder,
                           OrderMapper orderMapper, ProductMapper productMapper,
                           AppConfigMapper configMapper, NotificationService notificationService) {
        this.merchantMapper = merchantMapper;
        this.shopMapper = shopMapper;
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
        this.orderMapper = orderMapper;
        this.productMapper = productMapper;
        this.configMapper = configMapper;
        this.notificationService = notificationService;
    }

    /* ---------------- 商家身份 ---------------- */

    /**
     * 取当前商家档案：必须是 APPROVED 的商家，否则 40300。
     * 所有 B 端接口都以它做数据级隔离入口（后续查询再按 merchant_id 过滤）。
     */
    public Merchant requireMerchant(Long userId) {
        Merchant merchant = merchantMapper.findByUserId(userId);
        if (merchant == null) {
            throw BizException.forbidden("当前账号不是商家，无法进行该操作");
        }
        if (!Merchant.STATUS_APPROVED.equals(merchant.getStatus())) {
            throw BizException.forbidden("商家入驻审核未通过，暂不可用");
        }
        return merchant;
    }

    /**
     * 售卖侧校验：商家必须处于营业状态（merchant.status=APPROVED）。
     * 账号被平台禁用时 merchant.status=DISABLED，其商品不可浏览/加购/下单。
     */
    public void requireMerchantOpen(Long merchantId) {
        Merchant merchant = merchantId == null ? null : merchantMapper.findById(merchantId);
        if (merchant == null || !Merchant.STATUS_APPROVED.equals(merchant.getStatus())) {
            throw new BizException("商家已停业，暂无法购买该商品");
        }
    }

    public Map<String, Object> shopView(Long userId) {
        Merchant merchant = requireMerchant(userId);
        Shop shop = shopMapper.findByMerchantId(merchant.getId());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("merchant", merchant);
        data.put("shop", shop);
        return data;
    }

    @Transactional
    public Map<String, Object> updateShop(Long userId, String shopName, String description, String logoUrl) {
        Merchant merchant = requireMerchant(userId);
        Shop shop = shopMapper.findByMerchantId(merchant.getId());
        if (shop == null) {
            shop = new Shop();
            shop.setMerchantId(merchant.getId());
            shop.setShopName(shopName);
            shop.setDescription(description);
            shop.setLogoUrl(logoUrl);
            shop.setStatus("OPEN");
            shopMapper.insert(shop);
        } else {
            shop.setShopName(shopName);
            shop.setDescription(description);
            shop.setLogoUrl(logoUrl);
            shopMapper.update(shop);
        }
        return shopView(userId);
    }

    /* ---------------- 自助入驻 ---------------- */

    /** 入驻申请入参 */
    public record ApplyReq(String shopName, String merchantName, String mainCategory, String contact,
                           String contactPhone, String businessLicense, String description) {
    }

    /**
     * 提交 / 重新提交入驻申请：同一 user_id 只维护一行（uk_merchant_user），重提时清空驳回原因。
     * 已是商家（APPROVED）→ 40900。
     */
    @Transactional
    public Map<String, Object> apply(Long userId, ApplyReq req) {
        validateApply(req);
        User user = userMapper.findById(userId);
        if (user == null) {
            throw BizException.unauthorized("请先登录");
        }
        Merchant existing = merchantMapper.findByUserId(userId);
        if (existing != null && Merchant.STATUS_APPROVED.equals(existing.getStatus())) {
            throw BizException.conflict("该账号已是商家，无需重复申请");
        }
        if (existing != null && Merchant.STATUS_DISABLED.equals(existing.getStatus())) {
            throw BizException.conflict("该商家账号已被禁用，请联系平台");
        }

        LocalDateTime now = LocalDateTime.now();
        Merchant merchant = existing == null ? new Merchant() : existing;
        merchant.setUserId(userId);
        merchant.setMerchantName(req.merchantName().trim());
        merchant.setContact(req.contact());
        merchant.setContactPhone(req.contactPhone());
        merchant.setMainCategory(req.mainCategory().trim().toUpperCase());
        merchant.setBusinessLicense(req.businessLicense().trim());
        merchant.setStatus(Merchant.STATUS_PENDING);
        merchant.setRejectReason(null);
        merchant.setAppliedAt(now);
        merchant.setAuditedAt(null);

        if (existing == null) {
            merchantMapper.insert(merchant);
        } else {
            merchantMapper.updateApplication(merchant);
        }
        // 店铺名/简介落到 shop（merchant 表不存店铺名），申请期间为 PENDING，审核通过后置 OPEN
        upsertApplyShop(merchant.getId(), req.shopName().trim(), req.description());

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("merchantId", merchant.getId());
        data.put("status", Merchant.STATUS_PENDING);
        data.put("appliedAt", now);

        // FR-11：入驻申请通知全体 ADMIN
        Map<String, String> params = new LinkedHashMap<>();
        params.put("merchantName", merchant.getMerchantName());
        params.put("shopName", req.shopName().trim());
        notificationService.notifyAllAdmins(NotificationEvent.MERCHANT_APPLY, params, merchant.getId());
        return data;
    }

    /** 查询当前账号的入驻状态：无申请返回 status=NONE */
    public Map<String, Object> applyStatus(Long userId) {
        Merchant merchant = merchantMapper.findByUserId(userId);
        Map<String, Object> data = new LinkedHashMap<>();
        if (merchant == null) {
            data.put("status", APPLY_NONE);
            return data;
        }
        Shop shop = shopMapper.findByMerchantId(merchant.getId());
        data.put("merchantId", merchant.getId());
        data.put("status", merchant.getStatus());
        data.put("shopName", shop == null ? null : shop.getShopName());
        data.put("merchantName", merchant.getMerchantName());
        data.put("mainCategory", merchant.getMainCategory());
        data.put("businessLicense", merchant.getBusinessLicense());
        data.put("contact", merchant.getContact());
        data.put("contactPhone", merchant.getContactPhone());
        data.put("rejectReason", merchant.getRejectReason());
        data.put("appliedAt", merchant.getAppliedAt());
        data.put("auditedAt", merchant.getAuditedAt());
        return data;
    }

    /**
     * 审核入驻申请（ADMIN）：
     * 通过 → 同一事务内 merchant.status=APPROVED + user.role='MERCHANT' + 店铺置 OPEN + audited_at；
     * 驳回 → status=REJECTED + reject_reason，申请人下次进入入驻页可见原因并修改重提。
     * 角色由 USER 升级为 MERCHANT 后，旧 JWT 里的 role 仍是 USER，因此响应要求前端重新登录。
     */
    @Transactional
    public Map<String, Object> auditApplication(Long merchantId, boolean approve, String remark) {
        Merchant merchant = merchantMapper.findById(merchantId);
        if (merchant == null) {
            throw BizException.notFound("入驻申请不存在");
        }
        if (!Merchant.STATUS_PENDING.equals(merchant.getStatus())) {
            throw BizException.conflict("该申请已处理（当前状态：" + merchant.getStatus() + "），请刷新列表");
        }
        if (approve) {
            merchantMapper.updateAudit(merchantId, Merchant.STATUS_APPROVED, null);
            userMapper.updateRole(merchant.getUserId(), "MERCHANT");
            Shop shop = shopMapper.findByMerchantId(merchantId);
            if (shop == null) {
                Shop created = new Shop();
                created.setMerchantId(merchantId);
                created.setShopName(merchant.getMerchantName() + "的店");
                created.setDescription("欢迎光临");
                created.setStatus("OPEN");
                shopMapper.insert(created);
            } else {
                shopMapper.updateStatus(merchantId, "OPEN");
            }
        } else {
            if (remark == null || remark.isBlank()) {
                throw new BizException("驳回入驻申请请填写原因");
            }
            merchantMapper.updateAudit(merchantId, Merchant.STATUS_REJECTED, remark.trim());
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("merchantId", merchantId);
        data.put("userId", merchant.getUserId());
        data.put("status", approve ? Merchant.STATUS_APPROVED : Merchant.STATUS_REJECTED);
        data.put("needRelogin", true);

        // FR-11：审核结果通知申请商家
        Shop shop = shopMapper.findByMerchantId(merchantId);
        Map<String, String> params = new LinkedHashMap<>();
        params.put("shopName", shop == null ? merchant.getMerchantName() : shop.getShopName());
        params.put("reason", remark == null ? "" : remark.trim());
        notificationService.notify(merchant.getUserId(),
                approve ? NotificationEvent.MERCHANT_APPROVED : NotificationEvent.MERCHANT_REJECTED,
                params, merchantId);
        return data;
    }

    /** 平台侧入驻申请 / 商家列表（status 为空 = 全部商家） */
    public PageResult<Map<String, Object>> platformApplications(String status, int page, int size) {
        int p = PageParams.page(page);
        int s = Math.min(Math.max(size, 1), 50);
        String st = (status == null || status.isBlank()) ? null : status.trim().toUpperCase();
        long total = merchantMapper.countApplications(st);
        List<Map<String, Object>> list = merchantMapper.findApplications(st, s, PageParams.offset(p, s));
        return new PageResult<>(list, total, p, s);
    }

    /* ---------------- 商家工作台概览 ---------------- */

    /** 今日订单数 / 待发货数 / 在售商品数 / 累计销售额 + 待发货角标 + 库存预警阈值 */
    public Map<String, Object> overview(Long userId) {
        Merchant merchant = requireMerchant(userId);
        long pendingShipment = orderMapper.countByMerchant(merchant.getId(), "PENDING_SHIPMENT");
        BigDecimal totalSales = orderMapper.sumSalesByMerchant(merchant.getId());

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("merchantId", merchant.getId());
        data.put("merchantName", merchant.getMerchantName());
        data.put("todayOrders", orderMapper.countTodayByMerchant(merchant.getId()));
        data.put("pendingShipment", pendingShipment);
        data.put("pendingShipmentCount", pendingShipment);
        data.put("onSaleProducts", productMapper.countSearch("ON_SALE", null, null, null,
                merchant.getId(), null, null, null, null, null));
        data.put("totalSales", totalSales == null ? BigDecimal.ZERO : totalSales);
        data.put("stockWarnThreshold", stockWarnThreshold());
        return data;
    }

    /* ---------------- 管理员手工建号（P2 兜底） ---------------- */

    /**
     * 管理员创建商家账号 + 店铺（自助入驻为主路径，此接口保留为内部兜底）。
     */
    @Transactional
    public Map<String, Object> createMerchant(String username, String rawPassword, String merchantName,
                                              String contact, String shopName) {
        if (userMapper.findByUsername(username) != null) {
            throw BizException.conflict("该用户名已存在");
        }
        User user = new User();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setNickname(merchantName);
        user.setPhone(contact);
        user.setRole("MERCHANT");
        user.setStatus("ENABLED");
        userMapper.insert(user);

        Merchant merchant = new Merchant();
        merchant.setUserId(user.getId());
        merchant.setMerchantName(merchantName);
        merchant.setContact(contact);
        merchant.setContactPhone(contact);
        merchant.setMainCategory("MULTI");
        merchant.setStatus(Merchant.STATUS_APPROVED);
        merchant.setAppliedAt(LocalDateTime.now());
        merchant.setAuditedAt(LocalDateTime.now());
        merchantMapper.insert(merchant);

        Shop shop = new Shop();
        shop.setMerchantId(merchant.getId());
        shop.setShopName(shopName == null || shopName.isBlank() ? merchantName + "的店" : shopName);
        shop.setDescription("欢迎光临");
        shop.setStatus("OPEN");
        shopMapper.insert(shop);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("userId", user.getId());
        data.put("merchantId", merchant.getId());
        data.put("shopId", shop.getId());
        data.put("username", username);
        return data;
    }

    /* ---------------- 内部工具 ---------------- */

    /** 主营类目白名单：Category 枚举 7 值 + MULTI */
    private static List<String> buildMainCategories() {
        List<String> list = new java.util.ArrayList<>(Category.codes());
        list.add("MULTI");
        return List.copyOf(list);
    }

    private void validateApply(ApplyReq req) {
        if (req == null) {
            throw new BizException("请填写入驻申请信息");
        }
        if (req.shopName() == null || req.shopName().isBlank()) {
            throw new BizException("请填写店铺名称");
        }
        if (req.merchantName() == null || req.merchantName().isBlank()) {
            throw new BizException("请填写商家名称");
        }
        if (req.mainCategory() == null || req.mainCategory().isBlank()) {
            throw new BizException("请选择主营类目");
        }
        if (!MAIN_CATEGORIES.contains(req.mainCategory().trim().toUpperCase())) {
            throw new BizException("主营类目必须是 " + String.join("/", MAIN_CATEGORIES) + " 之一");
        }
        if (req.businessLicense() == null || req.businessLicense().isBlank()) {
            throw new BizException("请填写营业执照号");
        }
        if (req.businessLicense().trim().length() > 60) {
            throw new BizException("营业执照号不超过 60 个字符");
        }
    }

    private void upsertApplyShop(Long merchantId, String shopName, String description) {
        Shop shop = shopMapper.findByMerchantId(merchantId);
        if (shop == null) {
            Shop created = new Shop();
            created.setMerchantId(merchantId);
            created.setShopName(shopName);
            created.setDescription(description);
            created.setStatus("PENDING");
            shopMapper.insert(created);
            return;
        }
        shop.setShopName(shopName);
        shop.setDescription(description);
        shop.setLogoUrl(shop.getLogoUrl());
        shopMapper.update(shop);
        shopMapper.updateStatus(merchantId, "PENDING");
    }

    private int stockWarnThreshold() {
        String value = configMapper.findValue(CONFIG_STOCK_WARN);
        if (value == null || value.isBlank()) {
            return DEFAULT_STOCK_WARN;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ex) {
            return DEFAULT_STOCK_WARN;
        }
    }
}

package com.example.fashion.admin.service;

import com.example.fashion.admin.domain.ColorHarmony;
import com.example.fashion.admin.repository.AppConfigMapper;
import com.example.fashion.admin.repository.ColorHarmonyMapper;
import com.example.fashion.common.BizException;
import com.example.fashion.common.PageResult;
import com.example.fashion.common.SecurityAuditService;
import com.example.fashion.merchant.domain.Merchant;
import com.example.fashion.merchant.repository.MerchantMapper;
import com.example.fashion.merchant.service.MerchantService;
import com.example.fashion.notification.domain.NotificationEvent;
import com.example.fashion.notification.service.NotificationService;
import com.example.fashion.order.repository.OrderMapper;
import com.example.fashion.product.domain.Product;
import com.example.fashion.product.domain.Tag;
import com.example.fashion.product.repository.ProductMapper;
import com.example.fashion.product.repository.SizeSpecMapper;
import com.example.fashion.product.repository.TagMapper;
import com.example.fashion.product.service.ProductService;
import com.example.fashion.recommend.service.RecommendParams;
import com.example.fashion.user.domain.User;
import com.example.fashion.user.repository.GuestSessionMapper;
import com.example.fashion.user.repository.UserMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.example.fashion.common.PageParams;

/**
 * 管理后台：商品审核、用户启停、标签字典、颜色协调矩阵、推荐容差参数、商家开户。
 */
@Service
public class AdminService {

    private final ProductService productService;
    private final ProductMapper productMapper;
    private final UserMapper userMapper;
    private final TagMapper tagMapper;
    private final ColorHarmonyMapper colorHarmonyMapper;
    private final AppConfigMapper configMapper;
    private final RecommendParams recommendParams;
    private final MerchantService merchantService;
    private final MerchantMapper merchantMapper;
    private final OrderMapper orderMapper;
    private final GuestSessionMapper guestSessionMapper;
    private final SizeSpecMapper sizeSpecMapper;
    private final NotificationService notificationService;
    /** 安全审计日志（角色/状态变更等） */
    private final SecurityAuditService securityAuditService;

    public AdminService(ProductService productService, ProductMapper productMapper, UserMapper userMapper,
                        TagMapper tagMapper, ColorHarmonyMapper colorHarmonyMapper, AppConfigMapper configMapper,
                        RecommendParams recommendParams, MerchantService merchantService, MerchantMapper merchantMapper,
                        OrderMapper orderMapper, GuestSessionMapper guestSessionMapper, SizeSpecMapper sizeSpecMapper,
                        NotificationService notificationService, SecurityAuditService securityAuditService) {
        this.productService = productService;
        this.productMapper = productMapper;
        this.userMapper = userMapper;
        this.tagMapper = tagMapper;
        this.colorHarmonyMapper = colorHarmonyMapper;
        this.configMapper = configMapper;
        this.recommendParams = recommendParams;
        this.merchantService = merchantService;
        this.merchantMapper = merchantMapper;
        this.orderMapper = orderMapper;
        this.guestSessionMapper = guestSessionMapper;
        this.sizeSpecMapper = sizeSpecMapper;
        this.notificationService = notificationService;
        this.securityAuditService = securityAuditService;
    }

    public Map<String, Object> stats() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("users", userMapper.countAll());
        data.put("merchants", merchantMapper.countAll());
        data.put("guests", guestSessionMapper.countAll());
        data.put("orders", orderMapper.countAll());
        data.put("colorHarmony", colorHarmonyMapper.countAll());
        data.put("sizeSpecs", sizeSpecMapper.countAll());
        data.put("pendingProducts", productMapper.countSearch("PENDING", null, null, null, null,
                null, null, null, null, null));
        data.put("onSaleProducts", productMapper.countSearch("ON_SALE", null, null, null, null,
                null, null, null, null, null));
        data.put("pendingMerchants", merchantMapper.countByStatus("PENDING"));
        return data;
    }

    /* ---------------- 商品审核 ---------------- */

    public PageResult<Map<String, Object>> products(String status, int page, int size) {
        return productService.list(status, null, null, null, null, null, null, null, null, page, size);
    }

    @Transactional
    public Map<String, Object> audit(Long productId, boolean approve, String remark) {
        if (!approve && (remark == null || remark.isBlank())) {
            throw new BizException("驳回商品请填写原因");
        }
        Map<String, Object> result = productService.audit(productId, approve, remark);
        // FR-11：商品审核结果通知发布商家
        Product product = productMapper.findById(productId);
        if (product != null) {
            Merchant merchant = merchantMapper.findById(product.getMerchantId());
            if (merchant != null) {
                Map<String, String> params = new LinkedHashMap<>();
                params.put("productName", product.getName());
                params.put("result", approve ? "审核通过" : "被驳回");
                params.put("remark", remark == null || remark.isBlank() ? "无备注" : remark.trim());
                notificationService.notify(merchant.getUserId(), NotificationEvent.PRODUCT_AUDITED,
                        params, productId);
            }
        }
        return result;
    }

    /* ---------------- 用户管理 ---------------- */

    public PageResult<Map<String, Object>> users(int page, int size) {
        int p = PageParams.page(page);
        int s = Math.min(Math.max(size, 1), 50);
        List<User> users = userMapper.page(s, PageParams.offset(p, s));
        List<Map<String, Object>> list = new ArrayList<>();
        for (User user : users) {
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("id", user.getId());
            view.put("username", user.getUsername());
            view.put("nickname", user.getNickname());
            view.put("phone", user.getPhone());
            view.put("role", user.getRole());
            view.put("status", user.getStatus());
            view.put("createdAt", user.getCreatedAt());
            list.add(view);
        }
        return new PageResult<>(list, userMapper.countAll(), p, s);
    }

    /**
     * 启停用户账号。商家身份联动（同一事务）：
     * 禁用 → user.status=DISABLED + merchant.status=DISABLED + 在售商品全部下架；
     * 恢复 → user.status=ENABLED + merchant.status=APPROVED + 被停业下架的商品恢复 ON_SALE
     * （P0-5 GAP-5：只还原 off_shelf_reason='DISABLE' 的商品；商家主动下架 MANUAL 保持 OFF_SALE，
     *  也不误将 PENDING/REJECTED 商品上架）。
     * 已产生的在途订单不回溯处理（历史数据）。
     */
    @Transactional
    public void updateUserStatus(Long userId, String status) {
        if (!"ENABLED".equals(status) && !"DISABLED".equals(status)) {
            throw new BizException("状态只能是 ENABLED 或 DISABLED");
        }
        User user = userMapper.findById(userId);
        if (user == null) {
            throw BizException.notFound("用户不存在");
        }
        if ("ADMIN".equals(user.getRole()) && "DISABLED".equals(status)) {
            throw new BizException("不能禁用管理员账号");
        }
        userMapper.updateStatus(userId, status);
        // 安全审计：账号状态变更（不记录密码/令牌等敏感信息）
        securityAuditService.log("user_status_changed",
                "userId", userId, "role", user.getRole(), "status", status);

        Merchant merchant = merchantMapper.findByUserId(userId);
        if (merchant == null) {
            // 普通用户被停用：FR-11 账号状态通知
            if ("DISABLED".equals(status)) {
                notificationService.notify(userId, NotificationEvent.ACCOUNT_DISABLED, Map.of(), userId);
            }
            return;
        }
        if ("DISABLED".equals(status)) {
            merchantMapper.updateStatusByUserId(userId, Merchant.STATUS_DISABLED);
            productMapper.updateStatusByMerchant(merchant.getId(), "OFF_SALE", "ON_SALE",
                    "商家账号被平台停用，商品自动下架", "DISABLE", null);
            // FR-11：店铺被停用通知
            Map<String, String> params = new LinkedHashMap<>();
            params.put("reason", "商家账号被平台停用");
            notificationService.notify(userId, NotificationEvent.MERCHANT_DISABLED, params, merchant.getId());
        } else {
            merchantMapper.updateStatusByUserId(userId, Merchant.STATUS_APPROVED);
            productMapper.updateStatusByMerchant(merchant.getId(), "ON_SALE", "OFF_SALE",
                    "商家恢复营业，商品自动恢复在售", null, "DISABLE");
        }
    }

    /* ---------------- 标签字典 ---------------- */

    public List<Tag> tags() {
        return tagMapper.findAll();
    }

    @Transactional
    public Tag createTag(Tag tag) {
        validateTag(tag);
        tagMapper.insert(tag);
        return tag;
    }

    @Transactional
    public Tag updateTag(Long id, Tag tag) {
        Tag existing = tagMapper.findById(id);
        if (existing == null) {
            throw BizException.notFound("标签不存在");
        }
        tag.setId(id);
        validateTag(tag);
        tagMapper.update(tag);
        return tag;
    }

    @Transactional
    public void deleteTag(Long id) {
        tagMapper.unbindAll(id);
        tagMapper.delete(id);
    }

    private void validateTag(Tag tag) {
        if (tag.getType() == null || !List.of("STYLE", "SEASON", "COLOR").contains(tag.getType())) {
            throw new BizException("标签类型必须是 STYLE/SEASON/COLOR");
        }
        if (tag.getName() == null || tag.getName().isBlank()) {
            throw new BizException("标签名称不能为空");
        }
        if (tag.getCode() == null || tag.getCode().isBlank()) {
            tag.setCode("t" + System.currentTimeMillis());
        }
        if (tag.getSortNo() == null) {
            tag.setSortNo(0);
        }
    }

    /* ---------------- 颜色协调矩阵 ---------------- */

    public List<ColorHarmony> colorHarmonies() {
        return colorHarmonyMapper.findAll();
    }

    @Transactional
    public ColorHarmony createHarmony(ColorHarmony harmony) {
        validateHarmony(harmony);
        colorHarmonyMapper.insert(harmony);
        return harmony;
    }

    @Transactional
    public ColorHarmony updateHarmony(Long id, ColorHarmony harmony) {
        ColorHarmony current = colorHarmonyMapper.findById(id);
        if (current == null) {
            throw BizException.notFound("配色记录不存在");
        }
        harmony.setId(id);
        validateHarmony(harmony);
        boolean samePair = (current.getColorA().equalsIgnoreCase(harmony.getColorA())
                && current.getColorB().equalsIgnoreCase(harmony.getColorB()))
                || (current.getColorA().equalsIgnoreCase(harmony.getColorB())
                && current.getColorB().equalsIgnoreCase(harmony.getColorA()));
        if (!samePair && colorHarmonyMapper.findScore(harmony.getColorA(), harmony.getColorB()) != null) {
            throw BizException.conflict("该颜色组合已存在其他记录");
        }
        colorHarmonyMapper.update(harmony);
        return harmony;
    }

    @Transactional
    public void deleteHarmony(Long id) {
        colorHarmonyMapper.delete(id);
    }

    private void validateHarmony(ColorHarmony harmony) {
        if (harmony.getColorA() == null || harmony.getColorB() == null
                || harmony.getColorA().isBlank() || harmony.getColorB().isBlank()) {
            throw new BizException("颜色编码不能为空");
        }
        if (harmony.getHarmonyScore() == null || harmony.getHarmonyScore() < 0 || harmony.getHarmonyScore() > 100) {
            throw new BizException("协调分应在 0-100 之间");
        }
    }

    /* ---------------- 推荐容差参数 ---------------- */

    public Map<String, Object> recommendParams() {
        RecommendParams.Snapshot snapshot = recommendParams.snapshot();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("tightTolerance", snapshot.tightTolerance());
        data.put("looseTolerance", snapshot.looseTolerance());
        data.put("weightChest", snapshot.weightChest());
        data.put("weightWaist", snapshot.weightWaist());
        data.put("weightHip", snapshot.weightHip());
        data.put("weightShoulder", snapshot.weightShoulder());
        data.put("preferenceBonus", snapshot.preferenceBonus());
        data.put("raw", configMapper.findAll());
        return data;
    }

    @Transactional
    public Map<String, Object> updateRecommendParams(Map<String, Double> values) {
        writeIfPresent(values, "tightTolerance", RecommendParams.K_TIGHT, "尺码偏紧容差(cm)", 0, 15);
        writeIfPresent(values, "looseTolerance", RecommendParams.K_LOOSE, "尺码偏松容差(cm)", 0, 25);
        writeIfPresent(values, "weightChest", RecommendParams.K_W_CHEST, "胸围权重", 0, 1);
        writeIfPresent(values, "weightWaist", RecommendParams.K_W_WAIST, "腰围权重", 0, 1);
        writeIfPresent(values, "weightHip", RecommendParams.K_W_HIP, "臀围权重", 0, 1);
        writeIfPresent(values, "weightShoulder", RecommendParams.K_W_SHOULDER, "肩宽权重", 0, 1);
        writeIfPresent(values, "preferenceBonus", RecommendParams.K_BONUS, "偏好加权上限", 0, 30);
        recommendParams.invalidate();
        return recommendParams();
    }

    private void writeIfPresent(Map<String, Double> values, String key, String configKey,
                                String remark, double min, double max) {
        Double value = values.get(key);
        if (value == null) {
            return;
        }
        if (value < min || value > max) {
            throw new BizException(remark + " 取值范围 " + min + "-" + max);
        }
        configMapper.upsert(configKey, String.valueOf(value), remark);
    }

    /* ---------------- 商家管理 + 入驻审核 ---------------- */

    /** 入驻申请 / 商家列表：status 为空返回全部商家，PENDING 即待审列表 */
    public PageResult<Map<String, Object>> merchantApplications(String status, int page, int size) {
        return merchantService.platformApplications(status, page, size);
    }

    /**
     * 审核入驻申请：通过 → merchant 置 APPROVED + user.role 升级 MERCHANT + 店铺置 OPEN（同一事务）；
     * 驳回 → 写回 reject_reason 供申请人查看。响应带 needRelogin=true（旧 JWT 里 role 仍是 USER）。
     */
    @Transactional
    public Map<String, Object> auditMerchantApplication(Long merchantId, boolean approve, String remark) {
        return merchantService.auditApplication(merchantId, approve, remark);
    }

    /* ---------------- 商家开户（P2 兜底） ---------------- */

    @Transactional
    public Map<String, Object> createMerchant(String username, String password, String merchantName,
                                              String contact, String shopName) {
        if (username == null || username.isBlank() || password == null || password.length() < 6) {
            throw new BizException("商家账号需填写用户名，且密码不少于 6 位");
        }
        return merchantService.createMerchant(username, password, merchantName, contact, shopName);
    }
}

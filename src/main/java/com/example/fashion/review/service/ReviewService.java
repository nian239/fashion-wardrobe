package com.example.fashion.review.service;

import com.example.fashion.admin.repository.AppConfigMapper;
import com.example.fashion.common.BizException;
import com.example.fashion.common.UserContext;
import com.example.fashion.community.domain.AuditRecord;
import com.example.fashion.community.repository.AuditRecordMapper;
import com.example.fashion.merchant.domain.Merchant;
import com.example.fashion.merchant.service.MerchantService;
import com.example.fashion.notification.domain.NotificationEvent;
import com.example.fashion.notification.service.NotificationService;
import com.example.fashion.order.domain.Order;
import com.example.fashion.order.domain.OrderItem;
import com.example.fashion.order.repository.OrderMapper;
import com.example.fashion.product.domain.Category;
import com.example.fashion.product.domain.Product;
import com.example.fashion.product.domain.ProductSku;
import com.example.fashion.product.repository.ProductMapper;
import com.example.fashion.product.repository.ProductSkuMapper;
import com.example.fashion.review.domain.OrderReview;
import com.example.fashion.review.repository.OrderReviewMapper;
import com.example.fashion.review.repository.ReviewHelpfulMapper;
import com.example.fashion.user.domain.BodyProfile;
import com.example.fashion.user.domain.BodyType;
import com.example.fashion.user.domain.User;
import com.example.fashion.user.repository.BodyProfileMapper;
import com.example.fashion.user.repository.UserMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import com.example.fashion.common.PageParams;

/**
 * 评价晒单 + 身材相似尺码参考（设计 02）。
 * <p>
 * - 评价资格：仅 COMPLETED 订单买家、一个 order_item 一条评价；
 * - 身材快照落在评价表，不实时读档案，保证历史聚合口径稳定；
 * - 服饰类评价默认展示「头像 + 昵称 + 身高 + 体重」，鞋/包/配饰因尺码具体而不展示身材；
 * - 列表只出 APPROVED；相似参考只输出聚合计数与尺码，绝不返回身份。
 */
@Service
public class ReviewService {

    private static final Set<String> SIZED = Set.of("TOP", "BOTTOM", "OUTER", "DRESS", "SHOES");
    private static final List<String> SENSITIVE = List.of(
            "加微信", "微信号", "刷单", "代刷", "私聊", "二维码", "返现", "广告推广");
    private static final int APPEND_WINDOW_DAYS = 30;

    private final OrderReviewMapper reviewMapper;
    private final ReviewHelpfulMapper helpfulMapper;
    private final OrderMapper orderMapper;
    private final ProductMapper productMapper;
    private final ProductSkuMapper skuMapper;
    private final BodyProfileMapper bodyProfileMapper;
    private final UserMapper userMapper;
    private final MerchantService merchantService;
    private final NotificationService notificationService;
    private final AppConfigMapper configMapper;
    private final AuditRecordMapper auditMapper;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public ReviewService(OrderReviewMapper reviewMapper, ReviewHelpfulMapper helpfulMapper,
                         OrderMapper orderMapper, ProductMapper productMapper, ProductSkuMapper skuMapper,
                         BodyProfileMapper bodyProfileMapper, UserMapper userMapper, MerchantService merchantService,
                         NotificationService notificationService, AppConfigMapper configMapper,
                         AuditRecordMapper auditMapper) {
        this.reviewMapper = reviewMapper;
        this.helpfulMapper = helpfulMapper;
        this.orderMapper = orderMapper;
        this.productMapper = productMapper;
        this.skuMapper = skuMapper;
        this.bodyProfileMapper = bodyProfileMapper;
        this.userMapper = userMapper;
        this.merchantService = merchantService;
        this.notificationService = notificationService;
        this.configMapper = configMapper;
        this.auditMapper = auditMapper;
    }

    public record ReviewReq(@NotNull @Positive Long orderItemId,
                            @NotNull @Min(1) @Max(5) Integer rating,
                            @NotBlank @Size(min = 10, max = 500) String content,
                            @Size(max = 6) List<@Size(max = 255) String> images,
                            @Size(max = 2) List<@Size(max = 255) String> videos,
                            String sizeLabel, Boolean withBody, BigDecimal height, BigDecimal weight,
                            String bodyType, Boolean anonymous) {
    }

    /* ---------------- 列表 / 摘要 ---------------- */

    public Map<String, Object> summary(Long productId) {
        Map<String, Object> row = reviewMapper.summary(productId);
        long count = row == null ? 0 : ((Number) row.get("cnt")).longValue();
        double avg = row == null ? 0 : ((Number) row.get("avgRating")).doubleValue();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("count", count);
        data.put("avgRating", Math.round(avg * 10) / 10.0);
        data.put("avgText", count == 0 ? "暂无评分" : String.format("%.1f", avg));
        return data;
    }

    public Map<String, Object> list(Long productId, String sort, int page, int size) {
        int p = PageParams.page(page);
        int s = Math.min(Math.max(size, 1), 30);
        String order = "helpful".equalsIgnoreCase(sort) ? "helpful" : "newest";
        long total = reviewMapper.countByProduct(productId, "APPROVED");
        Product product = productMapper.findById(productId);
        String category = product == null ? null : product.getCategory();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("list", reviewMapper.listByProduct(productId, "APPROVED", order, s, PageParams.offset(p, s))
                .stream().map((r) -> view(r, category)).toList());
        data.put("total", total);
        data.put("page", p);
        data.put("size", s);
        data.put("summary", summary(productId));
        return data;
    }

    /** 当前 USER 对该商品是否有可评价订单明细（前端决定是否展示「写评价」入口）。 */
    public Map<String, Object> eligible(Long productId) {
        Map<String, Object> data = new LinkedHashMap<>();
        List<Map<String, Object>> rows = reviewMapper.findEligibleItems(UserContext.userId(), productId);
        data.put("eligible", !rows.isEmpty());
        data.put("orderItemId", rows.isEmpty() ? null : rows.get(0).get("itemId"));
        data.put("sizeLabel", rows.isEmpty() ? null : rows.get(0).get("sizeLabel"));
        return data;
    }

    /* ---------------- 写 / 追评 / 有帮助 / 回复 / 审核 ---------------- */

    @Transactional
    public Map<String, Object> create(ReviewReq req) {
        if (req == null || req.orderItemId() == null) {
            throw new BizException("请指定要评价的订单明细");
        }
        // 先做表单校验：内容过短等输入错误应优先于「已评价」冲突返回 40000
        if (req.rating() == null || req.rating() < 1 || req.rating() > 5) {
            throw new BizException("评分必须是 1-5 星");
        }
        String content = requireText(req.content(), 10, 500, "评价内容需 10-500 字");
        String images = validateImages(req.images());
        String videos = validateVideos(req.videos());
        Long uid = UserContext.userId();
        OrderItem item = orderMapper.findItemById(req.orderItemId());
        if (item == null) {
            throw BizException.notFound("订单明细不存在");
        }
        Order order = orderMapper.findById(item.getOrderId());
        if (order == null) {
            throw BizException.notFound("订单不存在");
        }
        if (!order.getUserId().equals(uid)) {
            throw BizException.forbidden("无权评价他人的订单");
        }
        if (!"COMPLETED".equals(order.getStatus())) {
            throw new BizException("订单完成后才能评价");
        }
        if (reviewMapper.countByOrderItem(req.orderItemId()) > 0) {
            throw BizException.conflict("该商品已评价，可在订单详情中追评");
        }
        // R-08：历史 REJECTED 行仍占用 uk_review_order_item，重新提交前先清掉
        OrderReview rejected = reviewMapper.findRejectedByOrderItem(req.orderItemId());
        if (rejected != null) {
            reviewMapper.deleteRejected(rejected.getId());
        }
        Product product = productMapper.findById(item.getProductId());
        if (product == null) {
            throw BizException.notFound("商品不存在");
        }
        String size = trimToNull(req.sizeLabel());
        if (SIZED.contains(product.getCategory())) {
            if (size == null) {
                // 设计 02 §3.2：尺码默认预填订单明细的购买尺码，用户未显式填写时沿用订单口径
                size = trimToNull(item.getSizeLabel());
            }
            if (size == null) {
                throw new BizException("请选择购买尺码");
            }
            List<String> allowed = skuMapper.findByProductId(product.getId()).stream()
                    .map(ProductSku::getSizeLabel).filter(java.util.Objects::nonNull).toList();
            if (!allowed.contains(size)) {
                throw new BizException("尺码需从该商品的尺码中选择");
            }
        }

        BigDecimal height = null;
        BigDecimal weight = null;
        String bodyType = null;
        if (Boolean.TRUE.equals(req.withBody())) {
            BodyProfile profile = bodyProfileMapper.findByUserId(uid);
            height = req.height() != null ? req.height() : (profile == null ? null : profile.getHeight());
            weight = req.weight() != null ? req.weight() : (profile == null ? null : profile.getWeight());
            bodyType = trimToNull(req.bodyType()) != null
                    ? req.bodyType() : (profile == null ? null : profile.getBodyType());
            if (height == null || weight == null) {
                throw new BizException("标注身材需填写身高和体重");
            }
            if (height.compareTo(BigDecimal.valueOf(80)) < 0 || height.compareTo(BigDecimal.valueOf(250)) > 0) {
                throw new BizException("身高应在 80-250cm 之间");
            }
            if (weight.compareTo(BigDecimal.valueOf(20)) < 0 || weight.compareTo(BigDecimal.valueOf(300)) > 0) {
                throw new BizException("体重应在 20-300kg 之间");
            }
            bodyType = BodyType.normalize(bodyType);
        }

        String auto = configMapper.findValue("review_auto_approve");
        String status = "false".equalsIgnoreCase(auto) ? "PENDING" : "APPROVED";

        OrderReview review = new OrderReview();
        review.setOrderId(order.getId());
        review.setProductId(product.getId());
        review.setUserId(uid);
        review.setOrderItemId(item.getId());
        review.setRating(req.rating());
        review.setContent(content);
        review.setImages(images);
        review.setVideos(videos);
        review.setSizeLabel(size);
        review.setReviewHeight(height);
        review.setReviewWeight(weight);
        review.setReviewBodyType(bodyType);
        review.setAnonymous(req.anonymous() == null || req.anonymous() ? 1 : 0);
        review.setAuditStatus(status);
        reviewMapper.insert(review);
        return view(review, product.getCategory());
    }

    @Transactional
    public Map<String, Object> append(Long id, String content) {
        OrderReview review = requireReview(id);
        if (!review.getUserId().equals(UserContext.userId())) {
            throw BizException.forbidden("只能追评自己的评价");
        }
        LocalDateTime created = review.getCreatedAt();
        if (created != null && created.plusDays(APPEND_WINDOW_DAYS).isBefore(LocalDateTime.now())) {
            throw new BizException("评价超过 30 天，不能追评");
        }
        String text = requireText(content, 1, 500, "追评内容需 1-500 字");
        if (reviewMapper.append(id, text) == 0) {
            throw BizException.conflict("该评价已追评过");
        }
        return view(reviewMapper.findById(id));
    }

    @Transactional
    public void helpful(Long id) {
        OrderReview review = requireReview(id);
        if (!"APPROVED".equals(review.getAuditStatus())) {
            throw new BizException("该评价暂不可操作");
        }
        if (helpfulMapper.insertIgnore(id, UserContext.userId()) == 1) {
            reviewMapper.incHelpful(id);
        }
    }

    @Transactional
    public Map<String, Object> reply(Long id, String content) {
        OrderReview review = requireReview(id);
        Merchant merchant = merchantService.requireMerchant(UserContext.userId());
        Product product = productMapper.findById(review.getProductId());
        if (product == null || !merchant.getId().equals(product.getMerchantId())) {
            throw BizException.forbidden("只能回复自己店铺商品的评价");
        }
        String text = requireText(content, 1, 500, "回复内容需 1-500 字");
        if (reviewMapper.reply(id, text) == 0) {
            throw BizException.conflict("该评价已回复过");
        }
        return view(reviewMapper.findById(id));
    }

    @Transactional
    public Map<String, Object> audit(Long id, boolean approve, String remark) {
        OrderReview review = requireReview(id);
        reviewMapper.setAudit(id, approve ? "APPROVED" : "REJECTED");
        if (approve) {
            review.setAuditStatus("APPROVED");
            return view(review);
        }
        Product product = productMapper.findById(review.getProductId());
        Map<String, String> params = new LinkedHashMap<>();
        params.put("productName", product == null ? "商品" : product.getName());
        params.put("result", "未通过");
        params.put("remark", trimToNull(remark) == null ? "请修改后重新提交" : remark);
        notificationService.notify(review.getUserId(), NotificationEvent.REVIEW_AUDITED, params, id);

        // R-08：留痕写入已有 audit_record 表，再物理删除评价行释放 uk_review_order_item，
        // 否则用户永远无法对同一明细重新评价。
        writeAudit("REVIEW", id, "REJECT", remark);
        reviewMapper.deleteRejected(id);
        review.setAuditStatus("REJECTED");
        return view(review);
    }

    /** 审核留痕：复用社区模块已有的 audit_record，不改建表结构 */
    private void writeAudit(String targetType, Long targetId, String action, String remark) {
        AuditRecord record = new AuditRecord();
        record.setOperatorId(UserContext.userId());
        record.setTargetType(targetType);
        record.setTargetId(targetId);
        record.setAction(action);
        record.setRemark(trimToNull(remark));
        auditMapper.insert(record);
    }

    public Map<String, Object> pending(String status, int page, int size) {
        int p = PageParams.page(page);
        int s = Math.min(Math.max(size, 1), 30);
        String st = "APPROVED".equalsIgnoreCase(status) || "REJECTED".equalsIgnoreCase(status)
                ? status.toUpperCase() : "PENDING";
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("list", reviewMapper.listPending(st, s, PageParams.offset(p, s)).stream().map(this::view).toList());
        data.put("total", reviewMapper.countByStatus(st));
        data.put("page", p);
        data.put("size", s);
        return data;
    }

    /* ---------------- 身材相似尺码聚合（设计 02 §4） ---------------- */

    public Map<String, Object> similarSize(Long productId) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("total", 0);
        data.put("show", false);
        data.put("distribution", List.of());
        data.put("topSize", null);
        data.put("minSample", configInt("similar_min_sample", 10));

        if (!UserContext.loggedIn() || !"USER".equals(UserContext.role())) {
            data.put("reason", "LOGIN_REQUIRED");
            return data;
        }
        BodyProfile profile = bodyProfileMapper.findByUserId(UserContext.userId());
        if (profile == null || profile.getHeight() == null || profile.getWeight() == null) {
            data.put("reason", "PROFILE_INCOMPLETE");
            return data;
        }
        BigDecimal hTol = BigDecimal.valueOf(configInt("similar_height_tol", 5));
        BigDecimal wTol = BigDecimal.valueOf(configInt("similar_weight_tol", 5));
        List<Map<String, Object>> rows = reviewMapper.similarDistribution(productId,
                profile.getHeight().subtract(hTol), profile.getHeight().add(hTol),
                profile.getWeight().subtract(wTol), profile.getWeight().add(wTol));
        long total = 0;
        String topSize = null;
        long topCount = -1;
        List<Map<String, Object>> distribution = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            String size = row.get("sizeLabel") == null ? null : String.valueOf(row.get("sizeLabel"));
            long cnt = ((Number) row.get("cnt")).longValue();
            if (size == null) {
                continue;
            }
            total += cnt;
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("sizeLabel", size);
            item.put("count", cnt);
            distribution.add(item);
            if (cnt > topCount) {
                topCount = cnt;
                topSize = size;
            }
        }
        int min = configInt("similar_min_sample", 10);
        boolean show = total >= min;
        data.put("total", total);
        data.put("minSample", min);
        data.put("distribution", distribution);
        data.put("topSize", show ? topSize : null);
        data.put("show", show);
        data.put("reason", show ? null : "SAMPLE_TOO_SMALL");
        return data;
    }

    /* ---------------- 内部工具 ---------------- */

    private OrderReview requireReview(Long id) {
        OrderReview review = reviewMapper.findById(id);
        if (review == null) {
            throw BizException.notFound("评价不存在");
        }
        return review;
    }

    private int configInt(String key, int fallback) {
        String value = configMapper.findValue(key);
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private String requireText(String text, int min, int max, String message) {
        String t = trimToNull(text);
        if (t == null || t.length() < min || t.length() > max) {
            throw new BizException(message);
        }
        for (String word : SENSITIVE) {
            if (t.contains(word)) {
                throw new BizException("评价内容包含敏感词，请修改后重试");
            }
        }
        return t;
    }

    private String validateImages(List<String> images) {
        if (images == null || images.isEmpty()) {
            return null;
        }
        if (images.size() > 6) {
            throw new BizException("最多上传 6 张图片");
        }
        for (String url : images) {
            String u = trimToNull(url);
            if (u == null || !u.startsWith("/upload/") || u.contains("..") || u.length() > 255) {
                throw new BizException("图片地址不合法");
            }
        }
        try {
            return objectMapper.writeValueAsString(images);
        } catch (Exception ex) {
            throw new BizException("图片数据格式错误");
        }
    }

    /** 买家秀视频：最多 2 段，只允许本站 /upload/ 路径与 mp4/webm/mov 后缀 */
    private String validateVideos(List<String> videos) {
        if (videos == null || videos.isEmpty()) {
            return null;
        }
        if (videos.size() > 2) {
            throw new BizException("最多上传 2 段视频");
        }
        for (String url : videos) {
            String u = trimToNull(url);
            if (u == null || !u.startsWith("/upload/") || u.contains("..") || u.length() > 255
                    || !(u.endsWith(".mp4") || u.endsWith(".webm") || u.endsWith(".mov"))) {
                throw new BizException("视频地址不合法");
            }
        }
        try {
            return objectMapper.writeValueAsString(videos);
        } catch (Exception ex) {
            throw new BizException("视频数据格式错误");
        }
    }

    private List<String> readVideos(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() {
            });
        } catch (Exception ex) {
            return List.of();
        }
    }

    private List<String> readImages(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() {
            });
        } catch (Exception ex) {
            return List.of();
        }
    }

    /** 评价卡片展示名：默认展示昵称，匿名时用统一称谓 */
    private String displayName(String nickname, Integer anonymous) {
        if (anonymous != null && anonymous == 1) {
            return "匿名买家";
        }
        if (nickname == null || nickname.isBlank()) {
            return "衣橱买家";
        }
        return nickname;
    }

    private String timeText(LocalDateTime at) {
        if (at == null) {
            return "";
        }
        long minutes = Duration.between(at, LocalDateTime.now()).toMinutes();
        if (minutes < 1) {
            return "刚刚";
        }
        if (minutes < 60) {
            return minutes + "分钟前";
        }
        long hours = minutes / 60;
        if (hours < 24) {
            return hours + "小时前";
        }
        return at.format(DateTimeFormatter.ofPattern("MM-dd"));
    }

    /** 单条评价装配（追评/回复/审核等场景），品类需回查商品 */
    private Map<String, Object> view(OrderReview r) {
        Product product = productMapper.findById(r.getProductId());
        return view(r, product == null ? null : product.getCategory());
    }

    /**
     * ReviewVO：绝不返回 user_id / order_id。
     * 品类决定身份区内容：服饰展示头像+昵称+身高体重；鞋/包/配饰只展示头像+昵称。
     */
    private Map<String, Object> view(OrderReview r, String category) {
        User user = userMapper.findById(r.getUserId());
        boolean anonymous = r.getAnonymous() != null && r.getAnonymous() == 1;
        boolean showBody = Category.needsBodyReference(category)
                && r.getReviewHeight() != null && r.getReviewWeight() != null;
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", r.getId());
        view.put("rating", r.getRating());
        view.put("content", r.getContent());
        view.put("images", readImages(r.getImages()));
        view.put("videos", readVideos(r.getVideos()));
        view.put("sizeLabel", r.getSizeLabel());
        view.put("appendContent", r.getAppendContent());
        view.put("appendAt", r.getAppendAt());
        view.put("merchantReply", r.getMerchantReply());
        view.put("replyAt", r.getReplyAt());
        view.put("helpfulCount", r.getHelpfulCount() == null ? 0 : r.getHelpfulCount());
        view.put("auditStatus", r.getAuditStatus());
        view.put("nicknameMasked", displayName(user == null ? null : user.getNickname(), r.getAnonymous()));
        view.put("avatarUrl", anonymous || user == null ? null : user.getAvatarUrl());
        view.put("anonymous", anonymous);
        view.put("category", category);
        view.put("showBodyInfo", showBody);
        view.put("bodyTypeLabel", showBody ? BodyType.label(r.getReviewBodyType()) : null);
        view.put("height", showBody ? r.getReviewHeight() : null);
        view.put("weight", showBody ? r.getReviewWeight() : null);
        view.put("timeText", timeText(r.getCreatedAt()));
        view.put("createdAt", r.getCreatedAt());
        return view;
    }

    private String trimToNull(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        return s.trim();
    }
}

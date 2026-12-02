package com.example.fashion.community.service;

import com.example.fashion.admin.repository.AppConfigMapper;
import com.example.fashion.common.BizException;
import com.example.fashion.common.UserContext;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import com.example.fashion.community.domain.AuditRecord;
import com.example.fashion.community.domain.OutfitComment;
import com.example.fashion.community.domain.OutfitPost;
import com.example.fashion.community.domain.PostReport;
import com.example.fashion.community.repository.AuditRecordMapper;
import com.example.fashion.community.repository.OutfitCommentMapper;
import com.example.fashion.community.repository.OutfitPostMapper;
import com.example.fashion.community.repository.OutfitPostProductMapper;
import com.example.fashion.community.repository.PostLikeMapper;
import com.example.fashion.community.repository.PostReportMapper;
import com.example.fashion.notification.domain.NotificationEvent;
import com.example.fashion.notification.service.NotificationService;
import com.example.fashion.play.service.BadgeService;
import com.example.fashion.product.domain.Product;
import com.example.fashion.product.domain.Product;
import com.example.fashion.product.repository.ProductMapper;
import com.example.fashion.user.domain.BodyProfile;
import com.example.fashion.user.domain.User;
import com.example.fashion.user.repository.BodyProfileMapper;
import com.example.fashion.user.repository.UserMapper;
import com.example.fashion.wardrobe.domain.WardrobeItem;
import com.example.fashion.wardrobe.domain.WardrobeOutfit;
import com.example.fashion.wardrobe.repository.WardrobeItemMapper;
import com.example.fashion.wardrobe.repository.WardrobeOutfitMapper;
import com.example.fashion.wardrobe.service.WardrobeService;
import com.example.fashion.zone.domain.StyleZone;
import com.example.fashion.zone.repository.ZoneFollowMapper;
import com.example.fashion.zone.repository.ZoneMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.example.fashion.common.PageParams;

/**
 * 社区内容闭环（第二批）：发帖拆解、一键转分享、审核、内容流与互动治理。
 * <p>
 * 纪律：审核复用 audit_status 模式；公开流只出 APPROVED + PUBLISHED；
 * 身材相似流只按档案区间匹配，绝不返回发帖人身材数值；互动通知全部走 notification。
 */
@Service
    public class CommunityService {

    private static final Set<String> SENSITIVE = Set.of(
            "加微信", "微信号", "刷单", "代刷", "二维码", "返现", "广告推广");

    private final OutfitPostMapper postMapper;
    private final OutfitPostProductMapper postProductMapper;
    private final PostLikeMapper likeMapper;
    private final OutfitCommentMapper commentMapper;
    private final PostReportMapper reportMapper;
    private final AuditRecordMapper auditMapper;
    private final AppConfigMapper configMapper;
    private final ProductMapper productMapper;
    private final UserMapper userMapper;
    private final BodyProfileMapper bodyProfileMapper;
    private final WardrobeOutfitMapper outfitMapper;
    private final WardrobeItemMapper itemMapper;
    private final ZoneMapper zoneMapper;
    private final ZoneFollowMapper followMapper;
    private final NotificationService notificationService;
    private final WardrobeService wardrobeService;
    private final BadgeService badgeService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public CommunityService(OutfitPostMapper postMapper, OutfitPostProductMapper postProductMapper,
                            PostLikeMapper likeMapper, OutfitCommentMapper commentMapper,
                            PostReportMapper reportMapper, AuditRecordMapper auditMapper,
                            AppConfigMapper configMapper, ProductMapper productMapper,
                            UserMapper userMapper, BodyProfileMapper bodyProfileMapper,
                            WardrobeOutfitMapper outfitMapper, WardrobeItemMapper itemMapper,
                            ZoneMapper zoneMapper, ZoneFollowMapper followMapper,
                            NotificationService notificationService, WardrobeService wardrobeService,
                            BadgeService badgeService) {
        this.postMapper = postMapper;
        this.postProductMapper = postProductMapper;
        this.likeMapper = likeMapper;
        this.commentMapper = commentMapper;
        this.reportMapper = reportMapper;
        this.auditMapper = auditMapper;
        this.configMapper = configMapper;
        this.productMapper = productMapper;
        this.userMapper = userMapper;
        this.bodyProfileMapper = bodyProfileMapper;
        this.outfitMapper = outfitMapper;
        this.itemMapper = itemMapper;
        this.zoneMapper = zoneMapper;
        this.followMapper = followMapper;
        this.notificationService = notificationService;
        this.wardrobeService = wardrobeService;
        this.badgeService = badgeService;
    }

    public record PostReq(@NotBlank @Size(min = 2, max = 100) String title,
                          @NotBlank @Size(min = 2, max = 1000) String content,
                          @Size(max = 255) String coverUrl,
                          @Pattern(regexp = "^(?i)(SHARE|DISCUSS)?$", message = "帖子类型只能是 SHARE 或 DISCUSS") String postType,
                          @Positive Long zoneId,
                          @Size(max = 8) List<Long> productIds) {
    }

    public record AuditReq(boolean approve, @Size(max = 255) String remark) {
    }

    public record HandleReq(@NotBlank @Pattern(regexp = "^(?i)(REMOVE|REJECT)?$",
            message = "处理结果只能是 REMOVE 或 REJECT") String action,
            @Size(max = 255) String remark) {
    }

    public record CommentReq(@NotBlank @Size(min = 1, max = 500) String content) {
    }

    public record ReportReq(@NotBlank @Size(min = 2, max = 200) String reason) {
    }

    private record Validated(String title, String content, String coverUrl, String postType,
                             Long zoneId, List<Long> productIds) {
    }

    /* ---------------- 发帖 / 拆解 / 编辑 ---------------- */

    @Transactional
    public Map<String, Object> create(PostReq req) {
        Validated v = validate(req);
        OutfitPost post = new OutfitPost();
        post.setUserId(UserContext.userId());
        apply(post, v);
        post.setAuditStatus(autoAuditStatus());
        postMapper.insert(post);
        insertProducts(post.getId(), v.productIds());
        if ("APPROVED".equals(post.getAuditStatus())) badgeService.evaluateCreator(post.getUserId());
        return detail(post.getId(), UserContext.userId());
    }

    /** 一键转分享：衣橱搭配 + 衣物对应商品 → SHARE 帖；无对应商品的衣物跳过。 */
    @Transactional
    public Map<String, Object> createFromOutfit(Long outfitId, Long zoneId) {
        if (outfitId == null) {
            throw new BizException("请指定要分享的搭配");
        }
        WardrobeOutfit outfit = outfitMapper.findById(outfitId);
        if (outfit == null) {
            throw BizException.notFound("搭配不存在");
        }
        String ownerId = UserContext.requireOwnerId();
        if (!UserContext.OWNER_USER.equals(outfit.getOwnerType()) || !ownerId.equals(outfit.getOwnerId())) {
            throw BizException.forbidden("只能分享自己的搭配");
        }

        List<Long> itemIds = new ArrayList<>();
        addIfPresent(itemIds, outfit.getTopItemId());
        addIfPresent(itemIds, outfit.getBottomItemId());
        addIfPresent(itemIds, outfit.getDressItemId());
        addIfPresent(itemIds, outfit.getShoesItemId());
        addIfPresent(itemIds, outfit.getBagItemId());
        itemIds.addAll(parseAccessoryIds(outfit.getAccessoryItemIds()));

        List<Long> productIds = new ArrayList<>();
        if (!itemIds.isEmpty()) {
            // 批量装配：先收集候选商品 id，再一次 IN 查询过滤掉已下架/删除的商品（消除 N+1）
            Set<Long> seen = new LinkedHashSet<>();
            List<Long> candidateIds = new ArrayList<>();
            for (WardrobeItem item : itemMapper.listByIds(itemIds)) {
                Long pid = item == null ? null : item.getProductId();
                if (pid == null || !seen.add(pid)) {
                    continue;
                }
                candidateIds.add(pid);
            }
            if (!candidateIds.isEmpty()) {
                Set<Long> alive = new HashSet<>();
                for (Product product : productMapper.findByIds(candidateIds)) {
                    alive.add(product.getId());
                }
                for (Long pid : candidateIds) {
                    if (alive.contains(pid)) {
                        productIds.add(pid);
                    }
                }
            }
        }
        if (productIds.isEmpty()) {
            throw new BizException("该搭配没有可拆解的商品，无法一键转分享");
        }

        String name = trimToNull(outfit.getOutfitName());
        String title = name == null ? "我的搭配分享" : name;
        if (title.length() > 100) title = title.substring(0, 100);
        String content = "来自衣橱搭配「" + (name == null ? "未命名搭配" : name)
                + "」，已拆解 " + productIds.size() + " 件同款单品，点单品卡可直接跳买。";
        PostReq req = new PostReq(title, content, outfit.getPreviewUrl(), "SHARE", zoneId, productIds);
        return create(req);
    }

    @Transactional
    public Map<String, Object> update(Long id, PostReq req) {
        OutfitPost post = requirePost(id);
        requireOwner(post, "只能编辑自己的帖子");
        if ("REMOVED".equals(post.getStatus())) {
            throw BizException.conflict("已下架的帖子不可编辑");
        }
        Validated v = validate(req);
        apply(post, v);
        String status = autoAuditStatus();
        post.setAuditStatus(status);
        post.setRejectReason(null);
        postMapper.updateOwned(post);
        postProductMapper.deleteByPostId(id);
        insertProducts(id, v.productIds());
        if ("APPROVED".equals(status)) badgeService.evaluateCreator(post.getUserId());
        return detail(id, UserContext.userId());
    }

    @Transactional
    public void delete(Long id) {
        OutfitPost post = requirePost(id);
        requireOwner(post, "只能删除自己的帖子");
        postProductMapper.deleteByPostId(id);
        likeMapper.deleteByPostId(id);
        commentMapper.deleteByPostId(id);
        reportMapper.deleteByPostId(id);
        postMapper.deleteOwned(id, UserContext.userId());
    }

    /* ---------------- 内容流 / 详情 / 我的 ---------------- */

    @Transactional(readOnly = true)
    public Map<String, Object> feed(String tab, Long zoneId, int page, int size) {
        String t = tab == null || tab.isBlank() ? "hot" : tab.trim().toLowerCase();
        int p = PageParams.page(page);
        int s = Math.min(Math.max(size, 1), 30);
        Long viewerId = UserContext.userId();

        List<OutfitPost> rows;
        long total;
        String reason = null;
        if ("similar".equals(t)) {
            if (viewerId == null) {
                throw BizException.unauthorized("登录后才能查看相似身材内容流");
            }
            BodyProfile profile = bodyProfileMapper.findByUserId(viewerId);
            if (profile == null || profile.getHeight() == null || profile.getWeight() == null) {
                reason = "PROFILE_INCOMPLETE";
                rows = List.of();
                total = 0;
            } else {
                BigDecimal hTol = BigDecimal.valueOf(configInt("similar_height_tol", 5));
                BigDecimal wTol = BigDecimal.valueOf(configInt("similar_weight_tol", 5));
                rows = postMapper.listSimilar(viewerId,
                        profile.getHeight().subtract(hTol), profile.getHeight().add(hTol),
                        profile.getWeight().subtract(wTol), profile.getWeight().add(wTol),
                        zoneId, s, PageParams.offset(p, s));
                total = postMapper.countSimilar(viewerId,
                        profile.getHeight().subtract(hTol), profile.getHeight().add(hTol),
                        profile.getWeight().subtract(wTol), profile.getWeight().add(wTol), zoneId);
            }
        } else if ("follow".equals(t)) {
            if (viewerId == null) {
                reason = "LOGIN_REQUIRED";
                rows = List.of();
                total = 0;
            } else {
                List<Long> zoneIds = followMapper.findZoneIdsByUser(viewerId);
                if (zoneId != null) {
                    zoneIds = zoneIds.contains(zoneId) ? List.of(zoneId) : List.of();
                }
                if (zoneIds.isEmpty()) {
                    rows = List.of();
                    total = 0;
                } else {
                    rows = postMapper.listByZones(zoneIds, s, PageParams.offset(p, s));
                    total = postMapper.countByZones(zoneIds);
                }
            }
        } else {
            t = "hot";
            rows = postMapper.listFeed(zoneId, "hot", s, PageParams.offset(p, s));
            total = postMapper.countFeed(zoneId);
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("tab", t);
        data.put("zoneId", zoneId);
        data.put("list", rows.stream().map(row -> cardView(row, viewerId)).toList());
        data.put("total", total);
        data.put("page", p);
        data.put("size", s);
        data.put("zones", zoneSummary());
        if (reason != null) data.put("reason", reason);
        if ("similar".equals(t)) data.put("matchLabel", "身高体重相近");
        return data;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> detail(Long id, Long viewerId) {
        OutfitPost post = requirePost(id);
        boolean owner = viewerId != null && viewerId.equals(post.getUserId());
        boolean admin = "ADMIN".equals(UserContext.role());
        if (!isPublicVisible(post) && !owner && !admin) {
            throw BizException.notFound("帖子不存在或已下架");
        }
        return detailView(post, viewerId);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> mine(int page, int size) {
        Long uid = UserContext.userId();
        int p = PageParams.page(page);
        int s = Math.min(Math.max(size, 1), 30);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("list", postMapper.listMine(uid, s, PageParams.offset(p, s)).stream()
                .map(post -> cardView(post, uid)).toList());
        data.put("total", postMapper.countMine(uid));
        data.put("page", p);
        data.put("size", s);
        return data;
    }

    /* ---------------- 互动 ---------------- */

    @Transactional
    public Map<String, Object> like(Long id) {
        Long uid = UserContext.userId();
        OutfitPost post = requireWritablePost(id);
        boolean created = likeMapper.insertIgnore(id, uid) == 1;
        if (created) {
            postMapper.incLike(id);
            notify(post, NotificationEvent.LIKE, "点赞", Map.of(), null);
        }
        badgeService.evaluateCreator(post.getUserId());
        return likeState(id, uid, created);
    }

    @Transactional
    public Map<String, Object> unlike(Long id) {
        Long uid = UserContext.userId();
        OutfitPost post = requirePost(id);
        boolean removed = likeMapper.delete(id, uid) == 1;
        if (removed) postMapper.decLike(id);
        badgeService.evaluateCreator(post.getUserId());
        return likeState(id, uid, !removed);
    }

    @Transactional
    public Map<String, Object> comment(Long id, String content) {
        Long uid = UserContext.userId();
        OutfitPost post = requireWritablePost(id);
        String text = requireText(content, 1, 500, "评论内容需 1-500 字");
        OutfitComment comment = new OutfitComment();
        comment.setPostId(id);
        comment.setUserId(uid);
        comment.setContent(text);
        commentMapper.insert(comment);
        Map<String, String> params = new LinkedHashMap<>();
        params.put("actorName", actorName(uid));
        params.put("postTitle", post.getTitle() == null ? "帖子" : post.getTitle());
        params.put("comment", text);
        params.put("postId", String.valueOf(id));
        notify(post, NotificationEvent.COMMENT, "评论", params, text);
        return commentView(comment);
    }

    public List<Map<String, Object>> comments(Long id) {
        OutfitPost post = requirePost(id);
        if (!isPublicVisible(post) && !isOwnerOrAdmin(post)) {
            throw BizException.notFound("帖子不存在或已下架");
        }
        return commentMapper.listVisibleByPost(id).stream().map(this::commentView).toList();
    }

    /** 收同款：直接复用 /api/wishlist 的收藏校验与写入逻辑。 */
    @Transactional
    public Map<String, Object> saveItem(Long id, Long productId) {
        Long uid = UserContext.userId();
        requireWritablePost(id);
        if (productId == null || postProductMapper.countInPost(id, productId) == 0) {
            throw BizException.notFound("该单品不在此帖拆解清单中");
        }
        wardrobeService.addWishlist(productId);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("postId", id);
        data.put("productId", productId);
        data.put("saved", true);
        return data;
    }

    @Transactional
    public Map<String, Object> reportPost(Long postId, String reason) {
        OutfitPost post = requirePost(postId);
        if (!isPublicVisible(post)) {
            throw BizException.notFound("帖子不存在或已下架");
        }
        return insertReport(null, postId, reason);
    }

    @Transactional
    public Map<String, Object> reportComment(Long commentId, String reason) {
        OutfitComment comment = commentMapper.findById(commentId);
        if (comment == null || !"VISIBLE".equals(comment.getStatus())) {
            throw BizException.notFound("评论不存在或已下架");
        }
        OutfitPost post = postMapper.findById(comment.getPostId());
        if (post == null || !isPublicVisible(post)) {
            throw BizException.notFound("评论所属帖子不可见");
        }
        return insertReport(commentId, null, reason);
    }

    private Map<String, Object> insertReport(Long commentId, Long postId, String reason) {
        String text = requireText(reason, 2, 200, "举报理由需 2-200 字");
        PostReport report = new PostReport();
        report.setPostId(postId);
        report.setCommentId(commentId);
        report.setUserId(UserContext.userId());
        report.setReason(text);
        reportMapper.insert(report);
        return reportView(report);
    }

    /* ---------------- 管理后台 ---------------- */

    public Map<String, Object> auditList(String status, int page, int size) {
        String st = normalizeAuditStatus(status);
        int p = PageParams.page(page);
        int s = Math.min(Math.max(size, 1), 30);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("list", postMapper.listByAuditStatus(st, s, PageParams.offset(p, s)).stream()
                .map(this::adminPostView).toList());
        data.put("total", postMapper.countByAuditStatus(st));
        data.put("page", p);
        data.put("size", s);
        data.put("status", st);
        return data;
    }

    @Transactional
    public Map<String, Object> audit(Long id, boolean approve, String remark) {
        OutfitPost post = requirePost(id);
        String reason = trimToNull(remark);
        if (!approve && reason == null) {
            throw new BizException("拒绝发布必须填写理由");
        }
        String status = approve ? "APPROVED" : "REJECTED";
        postMapper.setAudit(id, status, approve ? null : reason);

        Map<String, String> params = new LinkedHashMap<>();
        params.put("postTitle", post.getTitle() == null ? "帖子" : post.getTitle());
        params.put("result", approve ? "已通过审核" : "未通过审核");
        params.put("remark", approve ? "现在可以在社区内容流中展示" : reason);
        params.put("postId", String.valueOf(id));
        notificationService.notify(post.getUserId(), NotificationEvent.AUDIT_RESULT, params, id);
        writeAudit("POST", id, approve ? "POST_AUDIT_APPROVED" : "POST_AUDIT_REJECTED", reason);
        if (approve) badgeService.evaluateCreator(post.getUserId());
        return detail(id, post.getUserId());
    }

    public Map<String, Object> reportList(String status, int page, int size) {
        String st = status == null || status.isBlank() ? "PENDING" : status.trim().toUpperCase();
        if (!Set.of("PENDING", "RESOLVED", "REJECTED").contains(st)) st = "PENDING";
        int p = PageParams.page(page);
        int s = Math.min(Math.max(size, 1), 30);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("list", reportMapper.listByStatus(st, s, PageParams.offset(p, s)).stream()
                .map(this::adminReportView).toList());
        data.put("total", reportMapper.countByStatus(st));
        data.put("page", p);
        data.put("size", s);
        data.put("status", st);
        return data;
    }

    @Transactional
    public Map<String, Object> handleReport(Long id, String action, String remark) {
        PostReport report = reportMapper.findById(id);
        if (report == null) {
            throw BizException.notFound("举报不存在");
        }
        if (!"PENDING".equals(report.getStatus())) {
            throw BizException.conflict("该举报已处理");
        }
        String act = action == null ? "" : action.trim().toUpperCase();
        if (!Set.of("REMOVE", "REJECT").contains(act)) {
            throw new BizException("处理结果只能是 REMOVE 或 REJECT");
        }
        String note = trimToNull(remark);
        String targetTitle = "评论";
        String targetType = "COMMENT";
        Long targetId = report.getCommentId();
        if ("REMOVE".equals(act) && note == null) {
            note = "内容经核实已下架";
        }
        if (report.getPostId() != null) {
            OutfitPost post = postMapper.findById(report.getPostId());
            targetTitle = post == null || post.getTitle() == null ? "帖子" : post.getTitle();
            targetType = "POST";
            targetId = report.getPostId();
            if ("REMOVE".equals(act)) {
                postMapper.setRemoved(report.getPostId(), note);
            }
        } else if (report.getCommentId() != null) {
            if ("REMOVE".equals(act)) {
                commentMapper.setRemoved(report.getCommentId());
            }
        } else {
            throw new BizException("举报目标无效");
        }

        String result = "REMOVE".equals(act) ? "REMOVED" : "REJECTED";
        reportMapper.handle(id, "RESOLVED", result, UserContext.userId(), note);
        writeAudit(targetType, targetId, "REPORT_" + result,
                note == null ? report.getReason() : note);

        Map<String, String> params = new LinkedHashMap<>();
        params.put("targetTitle", targetTitle);
        params.put("result", "REMOVE".equals(act) ? "内容已下架" : "举报不成立，内容保留");
        params.put("remark", note == null ? "感谢你的反馈" : note);
        notificationService.notify(report.getUserId(), NotificationEvent.REPORT_RESULT, params, id);
        return reportView(reportMapper.findById(id));
    }

    /* ---------------- 内部工具 ---------------- */

    private Validated validate(PostReq req) {
        if (req == null) {
            throw new BizException("请填写帖子内容");
        }
        String title = requireText(req.title(), 2, 100, "标题需 2-100 字");
        String content = requireText(req.content(), 2, 1000, "正文需 2-1000 字");
        String cover = validateCover(req.coverUrl());
        String type = req.postType() == null || req.postType().isBlank()
                ? "SHARE" : req.postType().trim().toUpperCase();
        if (!Set.of("SHARE", "DISCUSS").contains(type)) {
            throw new BizException("帖子类型只能是 SHARE 或 DISCUSS");
        }
        Long zoneId = req.zoneId();
        if (zoneId != null) requireZone(zoneId);
        List<Long> ids = distinctProductIds(req.productIds());
        if ("SHARE".equals(type)) {
            if (ids.isEmpty() || ids.size() > 8) {
                throw new BizException("种草分享需拆解 1-8 个已存在商品");
            }
            List<Product> products = productMapper.findByIds(ids);
            if (products == null || products.size() != ids.size()) {
                throw BizException.notFound("拆解单品中包含不存在的商品");
            }
        } else if (!ids.isEmpty()) {
            throw new BizException("搭配讨论无需拆解单品");
        }
        return new Validated(title, content, cover, type, zoneId, ids);
    }

    private void apply(OutfitPost post, Validated v) {
        post.setTitle(v.title());
        post.setContent(v.content());
        post.setCoverUrl(v.coverUrl());
        post.setZoneId(v.zoneId());
        post.setPostType(v.postType());
    }

    private void insertProducts(Long postId, List<Long> productIds) {
        for (Long productId : productIds) {
            postProductMapper.insert(postId, productId);
        }
    }

    private List<Long> distinctProductIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) return List.of();
        Set<Long> seen = new LinkedHashSet<>();
        for (Long id : ids) {
            if (id == null) throw new BizException("商品ID不合法");
            seen.add(id);
        }
        return new ArrayList<>(seen);
    }

    private String autoAuditStatus() {
        String auto = configMapper.findValue("community_auto_approve");
        return "false".equalsIgnoreCase(auto) ? "PENDING" : "APPROVED";
    }

    private void requireZone(Long zoneId) {
        StyleZone zone = zoneMapper.findById(zoneId);
        if (zone == null || !"ENABLED".equals(zone.getStatus())) {
            throw BizException.notFound("分区不存在或已停用");
        }
    }

    private OutfitPost requirePost(Long id) {
        if (id == null) throw new BizException("请指定帖子");
        OutfitPost post = postMapper.findById(id);
        if (post == null) throw BizException.notFound("帖子不存在");
        return post;
    }

    private OutfitPost requireWritablePost(Long id) {
        OutfitPost post = requirePost(id);
        if (!isPublicVisible(post)) throw new BizException("该帖子暂不可互动");
        return post;
    }

    private boolean isPublicVisible(OutfitPost post) {
        return "APPROVED".equals(post.getAuditStatus()) && "PUBLISHED".equals(post.getStatus());
    }

    private boolean isOwnerOrAdmin(OutfitPost post) {
        Long uid = UserContext.userId();
        return (uid != null && uid.equals(post.getUserId())) || "ADMIN".equals(UserContext.role());
    }

    private void requireOwner(OutfitPost post, String message) {
        Long uid = UserContext.userId();
        if (uid == null || !uid.equals(post.getUserId())) {
            throw BizException.forbidden(message);
        }
    }

    private void writeAudit(String targetType, Long targetId, String action, String remark) {
        AuditRecord record = new AuditRecord();
        record.setOperatorId(UserContext.userId());
        record.setTargetType(targetType);
        record.setTargetId(targetId);
        record.setAction(action);
        record.setRemark(remark);
        auditMapper.insert(record);
    }

    private void notify(OutfitPost post, NotificationEvent event, String ignoredLabel,
                        Map<String, String> extraParams, String ignoredText) {
        Long uid = UserContext.userId();
        if (uid == null || uid.equals(post.getUserId())) return;
        Map<String, String> params = new LinkedHashMap<>();
        params.put("actorName", actorName(uid));
        params.put("postTitle", post.getTitle() == null ? "帖子" : post.getTitle());
        params.put("postId", String.valueOf(post.getId()));
        if (extraParams != null) params.putAll(extraParams);
        notificationService.notify(post.getUserId(), event, params, post.getId());
    }

    private String actorName(Long userId) {
        User user = userMapper.findById(userId);
        if (user == null) return "有用户";
        return trimToNull(user.getNickname()) == null
                ? (trimToNull(user.getUsername()) == null ? "有用户" : user.getUsername())
                : user.getNickname();
    }

    private String mask(Long userId) {
        User user = userMapper.findById(userId);
        String name = user == null ? null : trimToNull(user.getNickname());
        if (name == null && user != null) name = trimToNull(user.getUsername());
        if (name == null || name.isBlank()) return "用户***";
        return name.substring(0, 1) + "***";
    }

    private Map<String, Object> likeState(Long id, Long uid, boolean liked) {
        OutfitPost fresh = postMapper.findById(id);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("postId", id);
        data.put("liked", liked);
        data.put("likeCount", fresh == null || fresh.getLikeCount() == null ? 0 : fresh.getLikeCount());
        return data;
    }

    private List<Map<String, Object>> zoneSummary() {
        List<Map<String, Object>> zones = new ArrayList<>();
        for (Map<String, Object> row : postMapper.zoneCounts()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("zoneId", row.get("zoneId"));
            item.put("zoneName", row.get("zoneName"));
            Object count = row.get("postCount");
            item.put("postCount", count == null ? 0 : ((Number) count).longValue());
            zones.add(item);
        }
        return zones;
    }

    private Map<String, Object> cardView(OutfitPost post, Long viewerId) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", post.getId());
        view.put("title", post.getTitle());
        view.put("coverUrl", post.getCoverUrl());
        view.put("zoneId", post.getZoneId());
        view.put("zoneName", zoneName(post.getZoneId()));
        view.put("postType", post.getPostType());
        view.put("auditStatus", post.getAuditStatus());
        view.put("status", post.getStatus());
        view.put("likeCount", post.getLikeCount() == null ? 0 : post.getLikeCount());
        view.put("liked", viewerId != null && likeMapper.countExists(post.getId(), viewerId) > 0);
        view.put("nicknameMasked", mask(post.getUserId()));
        view.put("creator", badgeService.hasBadge(post.getUserId(), BadgeService.CREATOR_CODE));
        view.put("mine", viewerId != null && viewerId.equals(post.getUserId()));
        view.put("timeText", timeText(post.getCreatedAt()));
        view.put("createdAt", post.getCreatedAt());
        if (viewerId != null && viewerId.equals(post.getUserId())) {
            view.put("rejectReason", post.getRejectReason());
        }
        return view;
    }

    private Map<String, Object> detailView(OutfitPost post, Long viewerId) {
        Map<String, Object> view = cardView(post, viewerId);
        boolean owner = viewerId != null && viewerId.equals(post.getUserId());
        boolean admin = "ADMIN".equals(UserContext.role());
        view.put("content", post.getContent());
        view.put("products", productViews(post.getId(), post.getPostType()));
        view.put("comments", comments(post.getId()));
        view.put("commentCount", commentMapper.countByPost(post.getId()));
        if (owner || admin) {
            view.put("authorId", post.getUserId());
            view.put("rejectReason", post.getRejectReason());
        }
        return view;
    }

    private List<Map<String, Object>> productViews(Long postId, String postType) {
        if (!"SHARE".equals(postType)) return List.of();
        List<Long> ids = postProductMapper.listProductIds(postId);
        if (ids.isEmpty()) return List.of();
        Map<Long, Product> byId = new LinkedHashMap<>();
        for (Product p : productMapper.findByIds(ids)) byId.put(p.getId(), p);
        List<Map<String, Object>> views = new ArrayList<>();
        for (Long id : ids) {
            Product p = byId.get(id);
            if (p == null) continue;
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", p.getId());
            item.put("name", p.getName());
            item.put("price", p.getPrice());
            item.put("coverUrl", p.getCoverUrl());
            item.put("category", p.getCategory());
            item.put("productUrl", "/product.html?id=" + p.getId());
            views.add(item);
        }
        return views;
    }

    private Map<String, Object> commentView(OutfitComment comment) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", comment.getId());
        view.put("content", comment.getContent());
        view.put("nicknameMasked", mask(comment.getUserId()));
        view.put("mine", UserContext.userId() != null && UserContext.userId().equals(comment.getUserId()));
        view.put("timeText", timeText(comment.getCreatedAt()));
        view.put("createdAt", comment.getCreatedAt());
        return view;
    }

    private Map<String, Object> adminPostView(OutfitPost post) {
        Map<String, Object> view = cardView(post, UserContext.userId());
        view.put("content", post.getContent());
        view.put("authorId", post.getUserId());
        view.put("rejectReason", post.getRejectReason());
        view.put("products", productViews(post.getId(), post.getPostType()));
        return view;
    }

    private Map<String, Object> adminReportView(PostReport report) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", report.getId());
        view.put("postId", report.getPostId());
        view.put("commentId", report.getCommentId());
        view.put("userId", report.getUserId());
        view.put("reporterMasked", mask(report.getUserId()));
        view.put("reason", report.getReason());
        view.put("status", report.getStatus());
        view.put("result", report.getResult());
        view.put("remark", report.getRemark());
        view.put("createdAt", report.getCreatedAt());
        view.put("handledAt", report.getHandledAt());
        if (report.getPostId() != null) {
            OutfitPost post = postMapper.findById(report.getPostId());
            view.put("targetTitle", post == null ? "帖子" : post.getTitle());
            view.put("targetStatus", post == null ? null : post.getStatus());
        } else if (report.getCommentId() != null) {
            OutfitComment comment = commentMapper.findById(report.getCommentId());
            view.put("targetTitle", comment == null ? "评论" : comment.getContent());
            view.put("targetStatus", comment == null ? null : comment.getStatus());
        }
        return view;
    }

    private Map<String, Object> reportView(PostReport report) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", report.getId());
        view.put("postId", report.getPostId());
        view.put("commentId", report.getCommentId());
        view.put("reason", report.getReason());
        view.put("status", report.getStatus());
        view.put("result", report.getResult());
        view.put("remark", report.getRemark());
        view.put("createdAt", report.getCreatedAt());
        return view;
    }

    private String zoneName(Long zoneId) {
        if (zoneId == null) return null;
        StyleZone zone = zoneMapper.findById(zoneId);
        return zone == null ? null : zone.getName();
    }

    private String normalizeAuditStatus(String status) {
        String st = status == null || status.isBlank() ? "PENDING" : status.trim().toUpperCase();
        return Set.of("PENDING", "APPROVED", "REJECTED").contains(st) ? st : "PENDING";
    }

    private int configInt(String key, int fallback) {
        String value = configMapper.findValue(key);
        if (value == null || value.isBlank()) return fallback;
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private String validateCover(String coverUrl) {
        String cover = trimToNull(coverUrl);
        if (cover == null) return null;
        if (!cover.startsWith("/") || cover.contains("..") || cover.contains("://") || cover.length() > 255) {
            throw new BizException("封面地址不合法");
        }
        return cover;
    }

    private String requireText(String text, int min, int max, String message) {
        String t = trimToNull(text);
        if (t == null || t.length() < min || t.length() > max) {
            throw new BizException(message);
        }
        for (String word : SENSITIVE) {
            if (t.contains(word)) throw new BizException("内容包含敏感词，请修改后重试");
        }
        return t;
    }

    private String timeText(java.time.LocalDateTime at) {
        if (at == null) return "";
        long minutes = java.time.Duration.between(at, java.time.LocalDateTime.now()).toMinutes();
        if (minutes < 1) return "刚刚";
        if (minutes < 60) return minutes + "分钟前";
        long hours = minutes / 60;
        if (hours < 24) return hours + "小时前";
        return at.format(java.time.format.DateTimeFormatter.ofPattern("MM-dd"));
    }

    private List<Long> parseAccessoryIds(String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            List<Long> ids = objectMapper.readValue(json, new TypeReference<List<Long>>() {
            });
            return ids == null ? List.of() : ids;
        } catch (Exception ex) {
            return List.of();
        }
    }

    private void addIfPresent(List<Long> ids, Long id) {
        if (id != null) ids.add(id);
    }

    private String trimToNull(String s) {
        if (s == null || s.isBlank()) return null;
        return s.trim();
    }
}

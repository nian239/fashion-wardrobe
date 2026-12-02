package com.example.fashion.notification.service;

import com.example.fashion.common.BizException;
import com.example.fashion.notification.domain.Notification;
import com.example.fashion.notification.domain.NotificationCategory;
import com.example.fashion.notification.domain.NotificationEvent;
import com.example.fashion.notification.repository.NotificationMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.example.fashion.common.PageParams;

/**
 * 通知中心（FR-11 / 设计 01）：全站统一事件出口。
 * <p>
 * - 三类事件：TRADE 交易 / AUDIT 审核 / SYSTEM 系统；
 * - 事件码 → 标题/正文/跳转模板，生成时替换占位符；
 * - 占位符文本入库前做 HTML 转义，原始值另存 extra（JSON）供前端富展示；
 * - 频率控制：补货提醒同款同尺码 24 小时只生成一条；
 * - 数据归属：所有读写以登录 userId 定位，跨用户访问一律 40300。
 */
@Service
    public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    /** 补货提醒的频率控制窗口 */
    public static final Duration RESTOCK_ALERT_WINDOW = Duration.ofHours(24);

    private final NotificationMapper notificationMapper;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public NotificationService(NotificationMapper notificationMapper) {
        this.notificationMapper = notificationMapper;
    }

    /* ---------------- 生成 ---------------- */

    /**
     * 生成一条通知（接收人指定）。
     *
     * @param userId  接收人
     * @param event   事件码
     * @param params  模板占位符取值（如 orderNo / productName / size 等）
     * @param bizId   关联业务主键，可空
     */
    public Notification notify(Long userId, NotificationEvent event, Map<String, String> params, Long bizId) {
        if (userId == null) {
            return null;
        }
        Map<String, String> safeParams = params == null ? Map.of() : params;

        Notification n = new Notification();
        n.setUserId(userId);
        n.setType(event.getCode());
        n.setCategory(event.getCategory().name());
        n.setEventCode(event.getCode());
        n.setBizType(event.getBizType());
        n.setBizId(bizId);
        n.setTitle(render(event.getTitleTemplate(), safeParams, true));
        n.setContent(render(event.getContentTemplate(), safeParams, true));
        n.setLinkUrl(renderLink(event.getLinkTemplate(), safeParams));
        n.setExtra(writeJson(safeParams));
        n.setIsRead(0);
        notificationMapper.insert(n);
        log.info("notification_created userId={} event={} category={} bizId={}",
                userId, event.getCode(), event.getCategory(), bizId);
        return n;
    }

    /** 生成一条通知（无关联业务主键） */
    public Notification notify(Long userId, NotificationEvent event, Map<String, String> params) {
        return notify(userId, event, params, null);
    }

    /** 广播给全体 ADMIN（入驻申请等平台事件） */
    public int notifyAllAdmins(NotificationEvent event, Map<String, String> params, Long bizId) {
        int count = 0;
        for (Long adminId : notificationMapper.findUserIdsByRole("ADMIN")) {
            notify(adminId, event, params, bizId);
            count++;
        }
        return count;
    }

    /** 广播给全体用户（平台公告） */
    public int notifyAllUsers(NotificationEvent event, Map<String, String> params) {
        int count = 0;
        for (Long uid : notificationMapper.findUserIdsByRole("USER")) {
            notify(uid, event, params, null);
            count++;
        }
        return count;
    }

    /**
     * 补货提醒：同款同尺码 24 小时内只生成一条。
     *
     * @return true 表示真的生成了通知；false 表示被频率控制跳过
     */
    public boolean notifyRestock(Long userId, Long productId, String productName, String size) {
        if (userId == null || productId == null || size == null || size.isBlank()) {
            return false;
        }
        if (notificationMapper.countRestockAlert(userId, productId, size) > 0) {
            return false;
        }
        Map<String, String> params = new LinkedHashMap<>();
        params.put("productId", String.valueOf(productId));
        params.put("productName", productName == null ? "商品" : productName);
        params.put("size", size);
        notify(userId, NotificationEvent.RESTOCK_ALERT, params, productId);
        return true;
    }
    /* ---------------- 查询 ---------------- */

    /** 分页列表：category 可空（全部），unreadOnly 只返回未读 */
    @Transactional(readOnly = true)
    public Map<String, Object> list(Long userId, String category, boolean unreadOnly, int page, int size) {
        String cat = normalizeCategory(category);
        int p = PageParams.page(page);
        int s = Math.min(Math.max(size, 1), 50);

        long total;
        List<Notification> rows;
        if (cat != null && unreadOnly) {
            total = notificationMapper.countByCategory(userId, cat);
            rows = notificationMapper.listByCategoryUnread(userId, cat, s, PageParams.offset(p, s));
        } else if (cat != null) {
            total = notificationMapper.countByCategory(userId, cat);
            rows = notificationMapper.listByCategory(userId, cat, s, PageParams.offset(p, s));
        } else if (unreadOnly) {
            total = notificationMapper.countUnread(userId);
            rows = notificationMapper.listUnread(userId, s, PageParams.offset(p, s));
        } else {
            total = notificationMapper.countAll(userId);
            rows = notificationMapper.listAll(userId, s, PageParams.offset(p, s));
        }

        List<Map<String, Object>> list = new ArrayList<>();
        for (Notification n : rows) {
            list.add(view(n));
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("list", list);
        data.put("total", total);
        data.put("page", p);
        data.put("size", s);
        return data;
    }

    /** 未读总数 + 各分类未读数（顶栏角标 / Tab 小红点） */
    public Map<String, Object> unreadCount(Long userId) {
        Map<String, Object> byCategory = new LinkedHashMap<>();
        for (NotificationCategory c : NotificationCategory.values()) {
            byCategory.put(c.name(), notificationMapper.countUnreadByCategory(userId, c.name()));
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("total", notificationMapper.countUnread(userId));
        data.put("byCategory", byCategory);
        return data;
    }

    /* ---------------- 已读标记 ---------------- */

    /** 单条标记已读（幂等）：跨用户访问 40300 */
    public void markRead(Long userId, Long id) {
        Notification n = notificationMapper.findById(id);
        if (n == null) {
            throw BizException.notFound("消息不存在");
        }
        if (!n.getUserId().equals(userId)) {
            throw BizException.forbidden("无权操作他人的消息");
        }
        notificationMapper.markRead(id, userId);
    }

    /** 全部标记已读（可带分类）：幂等 */
    public int markAllRead(Long userId, String category) {
        String cat = normalizeCategory(category);
        if (cat == null) {
            return notificationMapper.markAllRead(userId);
        }
        return notificationMapper.markAllReadByCategory(userId, cat);
    }

    /* ---------------- 内部工具 ---------------- */

    private String normalizeCategory(String category) {
        if (category == null || category.isBlank()) {
            return null;
        }
        String up = category.trim().toUpperCase();
        if (!NotificationCategory.isValid(up)) {
            throw new BizException("消息分类只能是 TRADE / AUDIT / SYSTEM 之一");
        }
        return up;
    }
    /**
     * 模板渲染：把占位符替换为真实值。
     *
     * @param htmlEscape true 时对替换值做 HTML 转义（入库前转义，前端按 HTML 渲染）
     */
    private String render(String template, Map<String, String> params, boolean htmlEscape) {
        if (template == null || template.isBlank()) {
            return "";
        }
        String out = template;
        for (Map.Entry<String, String> e : params.entrySet()) {
            String value = e.getValue() == null ? "" : e.getValue();
            if (htmlEscape) {
                value = escapeHtml(value);
            }
            out = out.replace("{" + e.getKey() + "}", value);
        }
        // 清理未提供的占位符
        out = out.replaceAll("\\{[A-Za-z0-9_]+\\}", "");
        return trim(out, 500);
    }

    /** 跳转地址渲染：值做 URL 编码，并强制同源相对路径 */
    private String renderLink(String template, Map<String, String> params) {
        if (template == null || template.isBlank()) {
            return null;
        }
        String out = template;
        for (Map.Entry<String, String> e : params.entrySet()) {
            String value = e.getValue() == null ? "" : e.getValue();
            out = out.replace("{" + e.getKey() + "}", urlEncode(value));
        }
        out = out.replaceAll("\\{[A-Za-z0-9_]+\\}", "");
        // 同源相对路径：禁止外链与目录穿越
        if (!out.startsWith("/") || out.contains("..") || out.contains("://")) {
            return null;
        }
        return trim(out, 255);
    }

    /** HTML 转义 */
    public static String escapeHtml(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    private String urlEncode(String s) {
        try {
            return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8.name());
        } catch (UnsupportedEncodingException ex) {
            return "";
        }
    }

    private String trim(String s, int max) {
        if (s == null) {
            return "";
        }
        String t = s.trim();
        return t.length() <= max ? t : t.substring(0, max);
    }

    private String writeJson(Map<String, String> params) {
        if (params == null || params.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(params);
        } catch (Exception ex) {
            return null;
        }
    }

    private Map<String, Object> readJson(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception ex) {
            return null;
        }
    }

    /** NotificationVO 字段：id / category / eventCode / title / content / linkUrl / isRead / bizType / bizId / timeText / extra */
    private Map<String, Object> view(Notification n) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", n.getId());
        view.put("category", n.getCategory());
        view.put("eventCode", n.getEventCode());
        view.put("title", n.getTitle());
        view.put("content", n.getContent());
        view.put("linkUrl", n.getLinkUrl());
        view.put("isRead", n.getIsRead() != null && n.getIsRead() == 1);
        view.put("bizType", n.getBizType());
        view.put("bizId", n.getBizId());
        view.put("timeText", timeText(n.getCreatedAt()));
        view.put("createdAt", n.getCreatedAt());
        view.put("extra", readJson(n.getExtra()));
        return view;
    }

    /** 相对时间文案：刚刚 / N分钟前 / N小时前 / 昨天 / M月D日 */
    private String timeText(LocalDateTime createdAt) {
        if (createdAt == null) {
            return "";
        }
        LocalDateTime now = LocalDateTime.now();
        long minutes = java.time.Duration.between(createdAt, now).toMinutes();
        if (minutes < 1) {
            return "刚刚";
        }
        if (minutes < 60) {
            return minutes + "分钟前";
        }
        long hours = minutes / 60;
        if (hours < 24 && createdAt.toLocalDate().equals(now.toLocalDate())) {
            return hours + "小时前";
        }
        if (createdAt.toLocalDate().equals(now.toLocalDate().minusDays(1))) {
            return "昨天";
        }
        return createdAt.format(DateTimeFormatter.ofPattern("MM-dd"));
    }
}
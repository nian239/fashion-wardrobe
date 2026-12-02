package com.example.fashion.notification.controller;

import com.example.fashion.auth.RequireAuth;
import com.example.fashion.common.R;
import com.example.fashion.common.UserContext;
import com.example.fashion.notification.service.NotificationService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 通知中心接口（FR-11）。
 * <p>
 * 权限：裸 {@code @RequireAuth}（仅要求登录）——通知中心是全站基础设施，
 * 三角色（USER / MERCHANT / ADMIN）通用，是"显式角色"纪律的唯一例外。
 * 业务接口仍遵守显式角色纪律。
 */
@RestController
@RequestMapping("/api/notifications")
@RequireAuth
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    /** 分页列表：category 可选（TRADE/AUDIT/SYSTEM），unreadOnly 可选 */
    @GetMapping
    public R<Map<String, Object>> list(@RequestParam(required = false) String category,
                                       @RequestParam(defaultValue = "false") boolean unreadOnly,
                                       @RequestParam(defaultValue = "1") int page,
                                       @RequestParam(defaultValue = "20") int size) {
        return R.ok(notificationService.list(UserContext.userId(), category, unreadOnly, page, size));
    }

    /** 未读总数 + 各分类未读数（顶栏角标） */
    @GetMapping("/unread-count")
    public R<Map<String, Object>> unreadCount() {
        return R.ok(notificationService.unreadCount(UserContext.userId()));
    }

    /** 单条标记已读（幂等） */
    @PostMapping("/{id}/read")
    public R<Void> markRead(@PathVariable Long id) {
        notificationService.markRead(UserContext.userId(), id);
        return R.ok();
    }

    /** 全部标记已读（可带 category 只标记某类） */
    @PostMapping("/read-all")
    public R<Void> markAllRead(@RequestParam(required = false) String category) {
        notificationService.markAllRead(UserContext.userId(), category);
        return R.ok();
    }
}
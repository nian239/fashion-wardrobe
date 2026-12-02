package com.example.fashion.user.controller;

import com.example.fashion.auth.RequireAuth;
import com.example.fashion.common.R;
import com.example.fashion.common.UserContext;
import com.example.fashion.user.service.GuestService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 游客身份：免登录获取 guestId 并建立会话；登录后可主动触发数据合并。
 */
@RestController
@RequestMapping("/api/guest")
public class GuestController {

    private final GuestService guestService;

    public GuestController(GuestService guestService) {
        this.guestService = guestService;
    }

    @GetMapping("/session")
    public R<Map<String, Object>> session() {
        return R.ok(guestService.ensureSession(UserContext.guestId()));
    }

    @PostMapping("/merge")
    @RequireAuth
    public R<Map<String, Object>> merge() {
        String guestId = UserContext.guestId();
        if (guestId == null || guestId.isBlank()) {
            return R.ok(Map.of("merged", false, "reason", "当前无游客数据"));
        }
        return R.ok(guestService.merge(guestId, UserContext.userId()));
    }
}

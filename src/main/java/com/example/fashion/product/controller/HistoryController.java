package com.example.fashion.product.controller;

import com.example.fashion.auth.RequireAuth;
import com.example.fashion.auth.Role;
import com.example.fashion.common.R;
import com.example.fashion.common.UserContext;
import com.example.fashion.product.service.HistoryService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** P1-3 浏览足迹：仅登录 USER，游客访问返回 40100 */
@RestController
@RequestMapping("/api/history")
@RequireAuth(Role.USER)
public class HistoryController {

    private final HistoryService historyService;

    public HistoryController(HistoryService historyService) {
        this.historyService = historyService;
    }

    @PostMapping("/{productId}")
    public R<Map<String, Object>> record(@PathVariable Long productId) {
        return R.ok(historyService.record(UserContext.userId(), productId));
    }

    @GetMapping
    public R<Map<String, Object>> list() {
        return R.ok(historyService.list(UserContext.userId()));
    }

    @DeleteMapping("/{productId}")
    public R<Void> deleteOne(@PathVariable Long productId) {
        historyService.deleteOne(UserContext.userId(), productId);
        return R.ok();
    }

    @DeleteMapping
    public R<Void> clear() {
        historyService.clear(UserContext.userId());
        return R.ok();
    }
}

package com.example.fashion.zone.controller;

import com.example.fashion.auth.RequireAuth;
import com.example.fashion.auth.Role;
import com.example.fashion.common.PageResult;
import com.example.fashion.common.R;
import com.example.fashion.common.UserContext;
import com.example.fashion.zone.service.ZoneService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 用户侧风格分区接口：列表、详情、商品聚合、上新、关注。
 * 列表/详情/商品对游客开放；关注仅 USER，游客由拦截器返回 40100。
 */
@RestController
@RequestMapping("/api/zones")
public class ZoneController {

    private final ZoneService zoneService;

    public ZoneController(ZoneService zoneService) {
        this.zoneService = zoneService;
    }

    @GetMapping
    public R<List<Map<String, Object>>> list() {
        return R.ok(zoneService.list(false, UserContext.userId()));
    }

    @GetMapping("/{id}")
    public R<Map<String, Object>> detail(@PathVariable Long id) {
        return R.ok(zoneService.detail(id, UserContext.userId(), false));
    }

    @GetMapping("/{id}/products")
    public R<PageResult<Map<String, Object>>> products(@PathVariable Long id,
                                                       @RequestParam(defaultValue = "1") int page,
                                                       @RequestParam(defaultValue = "12") int size) {
        return R.ok(zoneService.products(id, page, size));
    }

    @GetMapping("/{id}/new-arrivals")
    public R<PageResult<Map<String, Object>>> newArrivals(@PathVariable Long id,
                                                          @RequestParam(defaultValue = "1") int page,
                                                          @RequestParam(defaultValue = "12") int size) {
        return R.ok(zoneService.newArrivals(id, page, size));
    }

    @PostMapping("/{id}/follow")
    @RequireAuth(Role.USER)
    public R<Map<String, Object>> follow(@PathVariable Long id) {
        boolean created = zoneService.follow(UserContext.userId(), id);
        return R.ok(Map.of("followed", true, "created", created));
    }

    @DeleteMapping("/{id}/follow")
    @RequireAuth(Role.USER)
    public R<Map<String, Object>> unfollow(@PathVariable Long id) {
        boolean removed = zoneService.unfollow(UserContext.userId(), id);
        return R.ok(Map.of("followed", false, "removed", removed));
    }
}

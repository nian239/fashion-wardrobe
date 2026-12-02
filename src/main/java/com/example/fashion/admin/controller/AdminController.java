package com.example.fashion.admin.controller;

import com.example.fashion.admin.domain.ColorHarmony;
import com.example.fashion.admin.service.AdminService;
import com.example.fashion.auth.RequireAuth;
import com.example.fashion.auth.Role;
import com.example.fashion.common.PageResult;
import com.example.fashion.common.R;
import com.example.fashion.product.domain.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 管理后台接口：全局限定 ADMIN 角色。
 */
@RestController
@RequestMapping("/api/admin")
@RequireAuth(Role.ADMIN)
public class AdminController {

    private final AdminService adminService;

    public AdminController(AdminService adminService) {
        this.adminService = adminService;
    }

    public record AuditReq(boolean approve, @Size(max = 255) String remark) {
    }

    public record UserStatusReq(@NotBlank String status) {
    }

    public record MerchantReq(@NotBlank String username, @NotBlank String password, @NotBlank String merchantName,
                             String contact, String shopName) {
    }

    public record ParamsReq(@NotNull @Size(max = 100) Map<@Size(max = 60) String, Double> values) {
    }

    @GetMapping("/stats")
    public R<Map<String, Object>> stats() {
        return R.ok(adminService.stats());
    }

    /* ---------- 商品审核 ---------- */

    @GetMapping("/products")
    public R<PageResult<Map<String, Object>>> products(@RequestParam(required = false) String status,
                                                       @RequestParam(defaultValue = "1") int page,
                                                       @RequestParam(defaultValue = "12") int size) {
        return R.ok(adminService.products(status, page, size));
    }

    @PostMapping("/products/{id}/audit")
    public R<Map<String, Object>> audit(@PathVariable Long id, @Valid @RequestBody AuditReq req) {
        return R.ok(adminService.audit(id, req.approve(), req.remark()));
    }

    /* ---------- 用户 ---------- */

    @GetMapping("/users")
    public R<PageResult<Map<String, Object>>> users(@RequestParam(defaultValue = "1") int page,
                                                    @RequestParam(defaultValue = "20") int size) {
        return R.ok(adminService.users(page, size));
    }

    @PostMapping("/users/{id}/status")
    public R<Void> userStatus(@PathVariable Long id, @Valid @RequestBody UserStatusReq req) {
        adminService.updateUserStatus(id, req.status());
        return R.ok();
    }

    /* ---------- 标签字典 ---------- */

    @GetMapping("/tags")
    public R<List<Tag>> tags() {
        return R.ok(adminService.tags());
    }

    @PostMapping("/tags")
    public R<Tag> createTag(@Valid @RequestBody Tag tag) {
        return R.ok(adminService.createTag(tag));
    }

    @PutMapping("/tags/{id}")
    public R<Tag> updateTag(@PathVariable Long id, @Valid @RequestBody Tag tag) {
        return R.ok(adminService.updateTag(id, tag));
    }

    @DeleteMapping("/tags/{id}")
    public R<Void> deleteTag(@PathVariable Long id) {
        adminService.deleteTag(id);
        return R.ok();
    }

    /* ---------- 颜色协调矩阵 ---------- */

    @GetMapping("/color-harmony")
    public R<List<ColorHarmony>> harmonies() {
        return R.ok(adminService.colorHarmonies());
    }

    @PostMapping("/color-harmony")
    public R<ColorHarmony> createHarmony(@Valid @RequestBody ColorHarmony harmony) {
        return R.ok(adminService.createHarmony(harmony));
    }

    @PutMapping("/color-harmony/{id}")
    public R<ColorHarmony> updateHarmony(@PathVariable Long id, @Valid @RequestBody ColorHarmony harmony) {
        return R.ok(adminService.updateHarmony(id, harmony));
    }

    @DeleteMapping("/color-harmony/{id}")
    public R<Void> deleteHarmony(@PathVariable Long id) {
        adminService.deleteHarmony(id);
        return R.ok();
    }

    /* ---------- 推荐参数 ---------- */

    @GetMapping("/recommend-params")
    public R<Map<String, Object>> params() {
        return R.ok(adminService.recommendParams());
    }

    @PutMapping("/recommend-params")
    public R<Map<String, Object>> updateParams(@Valid @RequestBody ParamsReq req) {
        return R.ok(adminService.updateRecommendParams(req.values() == null ? Map.of() : req.values()));
    }

    /* ---------- 商家管理 + 入驻审核 ---------- */

    /** 入驻申请列表：status=PENDING 为待审；不传 status 返回全部商家 */
    @GetMapping("/merchant-applications")
    public R<PageResult<Map<String, Object>>> merchantApplications(@RequestParam(required = false) String status,
                                                                  @RequestParam(defaultValue = "1") int page,
                                                                  @RequestParam(defaultValue = "20") int size) {
        return R.ok(adminService.merchantApplications(status, page, size));
    }

    /** 通过 / 驳回入驻申请；通过时同事务升级 user.role=MERCHANT 并建店铺 */
    @PostMapping("/merchant-applications/{id}/audit")
    public R<Map<String, Object>> auditMerchantApplication(@PathVariable Long id,
                                                           @Valid @RequestBody AuditReq req) {
        return R.ok(adminService.auditMerchantApplication(id, req.approve(), req.remark()));
    }

    /** 手工建商家账号（P2 兜底，主路径为自助入驻） */
    @PostMapping("/merchants")
    public R<Map<String, Object>> createMerchant(@Valid @RequestBody MerchantReq req) {
        return R.ok(adminService.createMerchant(req.username(), req.password(), req.merchantName(),
                req.contact(), req.shopName()));
    }
}

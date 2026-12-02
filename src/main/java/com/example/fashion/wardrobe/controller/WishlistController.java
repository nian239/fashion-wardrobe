package com.example.fashion.wardrobe.controller;

import com.example.fashion.auth.RequireAuth;
import com.example.fashion.auth.Role;
import com.example.fashion.common.R;
import com.example.fashion.wardrobe.service.WardrobeService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 想买收藏（与衣帽间衣物是两套独立数据，同一商品可同时存在于两处）。
 * 想买收藏是个人资产，仅普通用户可用：游客 40100，商家/管理员 40300。
 */
@RestController
@RequestMapping("/api/wishlist")
@RequireAuth(Role.USER)
public class WishlistController {

    private final WardrobeService wardrobeService;

    public WishlistController(WardrobeService wardrobeService) {
        this.wardrobeService = wardrobeService;
    }

    public record WishlistReq(@NotNull Long productId) {
    }

    public record AlertReq(@NotNull Long productId, @NotNull Long skuId) {
    }

    public record AlertOffReq(@NotNull Long productId) {
    }

    @GetMapping
    public R<List<Map<String, Object>>> list() {
        return R.ok(wardrobeService.wishlist());
    }

    @PostMapping
    public R<Void> add(@Valid @RequestBody WishlistReq req) {
        wardrobeService.addWishlist(req.productId());
        return R.ok();
    }

    @DeleteMapping("/{productId}")
    public R<Void> remove(@PathVariable Long productId) {
        wardrobeService.removeWishlist(productId);
        return R.ok();
    }

    @GetMapping("/state/{productId}")
    public R<Map<String, Object>> state(@PathVariable Long productId) {
        return R.ok(wardrobeService.state(productId));
    }

    /** 订阅缺货尺码到货提醒（每商品一期一个尺码） */
    @PostMapping("/alert")
    public R<Void> subscribeAlert(@Valid @RequestBody AlertReq req) {
        wardrobeService.subscribeAlert(req.productId(), req.skuId());
        return R.ok();
    }

    @PostMapping("/alert/off")
    public R<Void> offAlert(@Valid @RequestBody AlertOffReq req) {
        wardrobeService.offAlert(req.productId());
        return R.ok();
    }

    @GetMapping("/alert/state/{productId}")
    public R<Map<String, Object>> alertState(@PathVariable Long productId) {
        return R.ok(wardrobeService.alertState(productId));
    }
}

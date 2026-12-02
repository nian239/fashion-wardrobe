package com.example.fashion.review.controller;

import com.example.fashion.auth.RequireAuth;
import com.example.fashion.auth.Role;
import com.example.fashion.common.R;
import com.example.fashion.review.service.ReviewService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 买家评价（公开读 + 角色受限写）。
 * 游客可读评价列表与相似参考（样本不足返回 show=false），但不可写。
 */
@RestController
@RequestMapping("/api/reviews")
public class ReviewController {

    private final ReviewService reviewService;

    public ReviewController(ReviewService reviewService) {
        this.reviewService = reviewService;
    }

    public record AppendReq(@NotNull String content) {
    }

    public record ReplyReq(@NotNull String content) {
    }

    @GetMapping
    public R<Map<String, Object>> list(@RequestParam Long productId,
                                       @RequestParam(required = false, defaultValue = "newest") String sort,
                                       @RequestParam(defaultValue = "1") int page,
                                       @RequestParam(defaultValue = "10") int size) {
        return R.ok(reviewService.list(productId, sort, page, size));
    }

    @GetMapping("/summary")
    public R<Map<String, Object>> summary(@RequestParam Long productId) {
        return R.ok(reviewService.summary(productId));
    }

    @GetMapping("/similar-size")
    public R<Map<String, Object>> similarSize(@RequestParam Long productId) {
        return R.ok(reviewService.similarSize(productId));
    }

    @GetMapping("/eligible")
    @RequireAuth(Role.USER)
    public R<Map<String, Object>> eligible(@RequestParam Long productId) {
        return R.ok(reviewService.eligible(productId));
    }

    @PostMapping
    @RequireAuth(Role.USER)
    public R<Map<String, Object>> create(@Valid @RequestBody ReviewService.ReviewReq req) {
        return R.ok(reviewService.create(req));
    }

    @PostMapping("/{id}/append")
    @RequireAuth(Role.USER)
    public R<Map<String, Object>> append(@PathVariable Long id, @Valid @RequestBody AppendReq req) {
        return R.ok(reviewService.append(id, req.content()));
    }

    @PostMapping("/{id}/helpful")
    @RequireAuth(Role.USER)
    public R<Void> helpful(@PathVariable Long id) {
        reviewService.helpful(id);
        return R.ok();
    }

    @PostMapping("/{id}/reply")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> reply(@PathVariable Long id, @Valid @RequestBody ReplyReq req) {
        return R.ok(reviewService.reply(id, req.content()));
    }
}

package com.example.fashion.review.controller;

import com.example.fashion.auth.RequireAuth;
import com.example.fashion.auth.Role;
import com.example.fashion.common.R;
import com.example.fashion.review.service.ReviewService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import jakarta.validation.Valid;

/** 评价审核（ADMIN）：先审后显开关开启时的待审队列与通过/驳回。 */
@RestController
@RequestMapping("/api/admin/reviews")
@RequireAuth(Role.ADMIN)
public class ReviewAdminController {

    private final ReviewService reviewService;

    public ReviewAdminController(ReviewService reviewService) {
        this.reviewService = reviewService;
    }

    public record AuditReq(boolean approve, String remark) {
    }

    @GetMapping
    public R<Map<String, Object>> pending(@RequestParam(required = false) String status,
                                          @RequestParam(defaultValue = "1") int page,
                                          @RequestParam(defaultValue = "20") int size) {
        return R.ok(reviewService.pending(status, page, size));
    }

    @PostMapping("/{id}/audit")
    public R<Map<String, Object>> audit(@PathVariable Long id, @Valid @RequestBody AuditReq req) {
        return R.ok(reviewService.audit(id, req.approve(), req.remark()));
    }
}

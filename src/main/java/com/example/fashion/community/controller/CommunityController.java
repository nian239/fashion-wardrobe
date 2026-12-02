package com.example.fashion.community.controller;

import com.example.fashion.auth.RequireAuth;
import com.example.fashion.auth.Role;
import com.example.fashion.common.R;
import com.example.fashion.common.UserContext;
import com.example.fashion.community.service.CommunityService;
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
import jakarta.validation.Valid;

/** 社区内容流、发帖拆解、互动与举报（公开读 + USER 写）。 */
@RestController
@RequestMapping("/api/community")
public class CommunityController {

    private final CommunityService communityService;

    public CommunityController(CommunityService communityService) {
        this.communityService = communityService;
    }

    public record FromOutfitReq(Long zoneId) {
    }

    @GetMapping("/feed")
    public R<Map<String, Object>> feed(@RequestParam(required = false) Long zoneId,
                                       @RequestParam(defaultValue = "hot") String tab,
                                       @RequestParam(defaultValue = "1") int page,
                                       @RequestParam(defaultValue = "20") int size) {
        return R.ok(communityService.feed(tab, zoneId, page, size));
    }

    @GetMapping("/posts/mine")
    @RequireAuth(Role.USER)
    public R<Map<String, Object>> mine(@RequestParam(defaultValue = "1") int page,
                                       @RequestParam(defaultValue = "20") int size) {
        return R.ok(communityService.mine(page, size));
    }

    @GetMapping("/posts/{id}")
    public R<Map<String, Object>> detail(@PathVariable Long id) {
        return R.ok(communityService.detail(id, UserContext.userId()));
    }

    @GetMapping("/posts/{id}/comments")
    public R<List<Map<String, Object>>> comments(@PathVariable Long id) {
        return R.ok(communityService.comments(id));
    }

    @PostMapping("/posts")
    @RequireAuth(Role.USER)
    public R<Map<String, Object>> create(@Valid @RequestBody CommunityService.PostReq req) {
        return R.ok(communityService.create(req));
    }

    @PutMapping("/posts/{id}")
    @RequireAuth(Role.USER)
    public R<Map<String, Object>> update(@PathVariable Long id,
                                         @Valid @RequestBody CommunityService.PostReq req) {
        return R.ok(communityService.update(id, req));
    }

    @DeleteMapping("/posts/{id}")
    @RequireAuth(Role.USER)
    public R<Void> delete(@PathVariable Long id) {
        communityService.delete(id);
        return R.ok();
    }

    @PostMapping("/posts/from-outfit/{outfitId}")
    @RequireAuth(Role.USER)
    public R<Map<String, Object>> fromOutfit(@PathVariable Long outfitId,
                                             @Valid @RequestBody(required = false) FromOutfitReq req) {
        return R.ok(communityService.createFromOutfit(outfitId, req == null ? null : req.zoneId()));
    }

    @PostMapping("/posts/{id}/like")
    @RequireAuth(Role.USER)
    public R<Map<String, Object>> like(@PathVariable Long id) {
        return R.ok(communityService.like(id));
    }

    @DeleteMapping("/posts/{id}/like")
    @RequireAuth(Role.USER)
    public R<Map<String, Object>> unlike(@PathVariable Long id) {
        return R.ok(communityService.unlike(id));
    }

    @PostMapping("/posts/{id}/comments")
    @RequireAuth(Role.USER)
    public R<Map<String, Object>> comment(@PathVariable Long id,
                                          @Valid @RequestBody CommunityService.CommentReq req) {
        return R.ok(communityService.comment(id, req == null ? null : req.content()));
    }

    @PostMapping("/posts/{id}/items/{productId}/save")
    @RequireAuth(Role.USER)
    public R<Map<String, Object>> saveItem(@PathVariable Long id, @PathVariable Long productId) {
        return R.ok(communityService.saveItem(id, productId));
    }

    @PostMapping("/posts/{id}/report")
    @RequireAuth(Role.USER)
    public R<Map<String, Object>> reportPost(@PathVariable Long id,
                                             @Valid @RequestBody CommunityService.ReportReq req) {
        return R.ok(communityService.reportPost(id, req == null ? null : req.reason()));
    }

    @PostMapping("/comments/{id}/report")
    @RequireAuth(Role.USER)
    public R<Map<String, Object>> reportComment(@PathVariable Long id,
                                                @Valid @RequestBody CommunityService.ReportReq req) {
        return R.ok(communityService.reportComment(id, req == null ? null : req.reason()));
    }
}

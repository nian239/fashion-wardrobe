package com.example.fashion.community.controller;

import com.example.fashion.auth.RequireAuth;
import com.example.fashion.auth.Role;
import com.example.fashion.common.R;
import com.example.fashion.community.service.CommunityService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import jakarta.validation.Valid;

/** 社区管理后台：内容审核队列与举报处理队列。 */
@RestController
@RequestMapping("/api/admin/community")
@RequireAuth(Role.ADMIN)
public class CommunityAdminController {

    private final CommunityService communityService;

    public CommunityAdminController(CommunityService communityService) {
        this.communityService = communityService;
    }

    @GetMapping("/audit")
    public R<Map<String, Object>> auditList(@RequestParam(required = false) String status,
                                            @RequestParam(defaultValue = "1") int page,
                                            @RequestParam(defaultValue = "20") int size) {
        return R.ok(communityService.auditList(status, page, size));
    }

    @PostMapping("/audit/{id}")
    public R<Map<String, Object>> audit(@PathVariable Long id,
                                        @Valid @RequestBody CommunityService.AuditReq req) {
        boolean approve = req != null && req.approve();
        return R.ok(communityService.audit(id, approve, req == null ? null : req.remark()));
    }

    @GetMapping("/reports")
    public R<Map<String, Object>> reports(@RequestParam(required = false) String status,
                                          @RequestParam(defaultValue = "1") int page,
                                          @RequestParam(defaultValue = "20") int size) {
        return R.ok(communityService.reportList(status, page, size));
    }

    @PostMapping("/reports/{id}/handle")
    public R<Map<String, Object>> handle(@PathVariable Long id,
                                         @Valid @RequestBody CommunityService.HandleReq req) {
        return R.ok(communityService.handleReport(id, req == null ? null : req.action(),
                req == null ? null : req.remark()));
    }
}

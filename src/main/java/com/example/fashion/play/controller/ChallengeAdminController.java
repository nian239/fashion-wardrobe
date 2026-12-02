package com.example.fashion.play.controller;

import com.example.fashion.auth.RequireAuth;
import com.example.fashion.auth.Role;
import com.example.fashion.common.R;
import com.example.fashion.play.domain.ChallengeActivity;
import com.example.fashion.play.service.ChallengeService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/admin/challenges")
@RequireAuth(Role.ADMIN)
public class ChallengeAdminController {

    private final ChallengeService challengeService;

    public ChallengeAdminController(ChallengeService challengeService) {
        this.challengeService = challengeService;
    }

    public record StatusReq(String status) {
    }

    @GetMapping
    public R<List<Map<String, Object>>> list() {
        return R.ok(challengeService.list(null, null));
    }

    @PostMapping
    public R<Map<String, Object>> create(@Valid @RequestBody ChallengeActivity req) {
        return R.ok(challengeService.create(req));
    }

    @PutMapping("/{id}")
    public R<Map<String, Object>> update(@PathVariable Long id, @Valid @RequestBody ChallengeActivity req) {
        return R.ok(challengeService.update(id, req));
    }

    @PostMapping("/{id}/status")
    public R<Map<String, Object>> status(@PathVariable Long id, @Valid @RequestBody StatusReq req) {
        return R.ok(Map.of("changed", challengeService.changeStatus(id, req == null ? null : req.status())));
    }

    @DeleteMapping("/{id}")
    public R<Map<String, Object>> delete(@PathVariable Long id) {
        return R.ok(Map.of("deleted", challengeService.delete(id)));
    }
}

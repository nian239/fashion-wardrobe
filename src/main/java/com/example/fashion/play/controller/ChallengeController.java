package com.example.fashion.play.controller;

import com.example.fashion.auth.RequireAuth;
import com.example.fashion.auth.Role;
import com.example.fashion.common.R;
import com.example.fashion.common.UserContext;
import com.example.fashion.play.service.ChallengeService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/challenges")
public class ChallengeController {

    private final ChallengeService challengeService;

    public ChallengeController(ChallengeService challengeService) {
        this.challengeService = challengeService;
    }

    public record AttemptReq(List<Long> clothingIds) {
    }

    @GetMapping
    public R<List<Map<String, Object>>> list(@RequestParam(required = false) String status) {
        return R.ok(challengeService.list(status, UserContext.userId()));
    }

    @GetMapping("/{id}")
    public R<Map<String, Object>> detail(@PathVariable Long id) {
        return R.ok(challengeService.detail(id, UserContext.userId()));
    }

    @PostMapping("/{id}/attempts")
    @RequireAuth(Role.USER)
    public R<Map<String, Object>> attempt(@PathVariable Long id, @Valid @RequestBody AttemptReq req) {
        return R.ok(challengeService.attempt(UserContext.userId(), id, req == null ? List.of() : req.clothingIds()));
    }

    @GetMapping("/{id}/leaderboard")
    public R<List<Map<String, Object>>> leaderboard(@PathVariable Long id) {
        return R.ok(challengeService.leaderboard(id, UserContext.userId()));
    }
}

package com.example.fashion.play.controller;

import com.example.fashion.auth.RequireAuth;
import com.example.fashion.auth.Role;
import com.example.fashion.common.R;
import com.example.fashion.common.UserContext;
import com.example.fashion.play.service.ScoreService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** 客观分榜单：分数只来自规则引擎，公开可读 */
@RestController
public class ScoreController {

    private final ScoreService scoreService;

    public ScoreController(ScoreService scoreService) {
        this.scoreService = scoreService;
    }

    @PostMapping("/api/scores/outfits/{outfitId}")
    @RequireAuth(Role.USER)
    public R<Map<String, Object>> score(@PathVariable Long outfitId) {
        return R.ok(scoreService.scoreOutfit(UserContext.userId(), outfitId));
    }

    @GetMapping("/api/scores/ranking")
    public R<List<Map<String, Object>>> ranking(@RequestParam(required = false) Long zoneId,
                                                @RequestParam(defaultValue = "all") String period) {
        return R.ok(scoreService.ranking(zoneId, period, UserContext.userId()));
    }

    @GetMapping("/api/products/{id}/ranked-outfits")
    public R<List<Map<String, Object>>> rankedOutfits(@PathVariable Long id) {
        return R.ok(scoreService.rankedOutfits(id, UserContext.userId()));
    }

    /** 榜单 LOOK 公开预览（仅已上榜搭配）：让"看到 → 想学 → 参与"的玩法动线闭环 */
    @GetMapping("/api/scores/ranked-outfits/{outfitId}/preview")
    public R<Map<String, Object>> rankedOutfitPreview(@PathVariable Long outfitId) {
        return R.ok(scoreService.rankedOutfitPreview(outfitId));
    }
}

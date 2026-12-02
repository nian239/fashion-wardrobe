package com.example.fashion.marketing.controller;

import com.example.fashion.auth.RequireAuth;
import com.example.fashion.auth.Role;
import com.example.fashion.common.R;
import com.example.fashion.common.UserContext;
import com.example.fashion.marketing.service.MarketingService;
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

@RestController
public class MarketingController {

    private final MarketingService marketingService;

    public MarketingController(MarketingService marketingService) {
        this.marketingService = marketingService;
    }

    /* ---------------- 买家：查看活动、领取优惠券 ---------------- */

    @GetMapping("/api/marketing/campaigns")
    public R<List<Map<String, Object>>> campaigns(@RequestParam(required = false) Long productId) {
        return R.ok(marketingService.activeCampaigns(productId));
    }

    @PostMapping("/api/marketing/coupons/{campaignId}/claim")
    @RequireAuth(Role.USER)
    public R<Map<String, Object>> claim(@PathVariable Long campaignId) {
        return R.ok(marketingService.claimCoupon(UserContext.userId(), campaignId));
    }

    @GetMapping("/api/marketing/coupons/mine")
    @RequireAuth(Role.USER)
    public R<List<Map<String, Object>>> myCoupons() {
        return R.ok(marketingService.myCoupons());
    }

    /* ---------------- 商家：配置活动 ---------------- */

    @GetMapping("/api/merchant/marketing/campaigns")
    @RequireAuth(Role.MERCHANT)
    public R<List<Map<String, Object>>> merchantCampaigns() {
        return R.ok(marketingService.merchantCampaigns(UserContext.userId()));
    }

    @PostMapping("/api/merchant/marketing/campaigns")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> createCampaign(@RequestBody Map<String, Object> body) {
        return R.ok(marketingService.createCampaign(UserContext.userId(), body));
    }

    @PutMapping("/api/merchant/marketing/campaigns/{id}/status")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> updateStatus(@PathVariable Long id, @RequestParam String status) {
        return R.ok(Map.of("changed", marketingService.updateCampaignStatus(UserContext.userId(), id, status)));
    }
}

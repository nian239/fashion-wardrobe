package com.example.fashion.recommend.controller;

import com.example.fashion.common.R;
import com.example.fashion.recommend.service.StylistService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** P2-1 AI 造型师：游客可读，纯商品库规则计算 */
@RestController
@RequestMapping("/api/stylist")
public class StylistController {

    private final StylistService stylistService;

    public StylistController(StylistService stylistService) {
        this.stylistService = stylistService;
    }

    @GetMapping("/suggest")
    public R<Map<String, Object>> suggest(@RequestParam Long productId,
                                          @RequestParam(defaultValue = "5") int limit) {
        return R.ok(stylistService.suggest(productId, limit));
    }
}

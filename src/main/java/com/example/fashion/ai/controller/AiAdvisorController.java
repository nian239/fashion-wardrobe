package com.example.fashion.ai.controller;

import com.example.fashion.ai.service.AiAdvisorService;
import com.example.fashion.common.R;
import com.example.fashion.common.RateLimiter;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;

/**
 * AI 尺码与搭配顾问：只读对话接口。未标注 @RequireAuth，游客可用；
 * 仅暴露 chat 一个入口，不提供任何下单/退款等写操作。
 */
@RestController
@RequestMapping("/api/ai")
public class AiAdvisorController {

    private final AiAdvisorService aiAdvisorService;
    private final RateLimiter rateLimiter;

    public AiAdvisorController(AiAdvisorService aiAdvisorService, RateLimiter rateLimiter) {
        this.aiAdvisorService = aiAdvisorService;
        this.rateLimiter = rateLimiter;
    }

    public record ChatRequest(@Size(min = 1, max = 500) String message) {
    }

    @PostMapping("/chat")
    public R<Map<String, Object>> chat(@Valid @RequestBody(required = false) ChatRequest request) {
        // 限流：按 IP 滑动窗口，超限返回 42900（HTTP 429），防止被当作免费算力滥用
        rateLimiter.check("ai-chat", "ip");
        return R.ok(aiAdvisorService.chat(request == null ? null : request.message()));
    }
}

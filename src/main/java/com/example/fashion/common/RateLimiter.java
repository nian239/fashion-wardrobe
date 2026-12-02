package com.example.fashion.common;

import com.example.fashion.config.AppProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 滑动窗口限流器（内存实现，单实例够用）。
 * <p>
 * 目标：登录/注册防爆破、上传与 AI 对话防刷。
 * 阈值默认放宽（见 application.yml 的 app.rate-limit），保证回归脚本与演示账号不会被锁死；
 * 可通过 APP_RATE_LIMIT_ENABLED=false 整体关闭。
 */
@Component
public class RateLimiter {

    private final AppProperties props;

    /** key → 最近 N 次请求的时间戳（毫秒） */
    private final Map<String, Deque<Long>> buckets = new ConcurrentHashMap<>();

    public RateLimiter(AppProperties props) {
        this.props = props;
    }

    /**
     * 命中限流则抛 42900，否则放行。
     * @param bucket 业务桶（login / register / upload / ai-chat）
     * @param key    限流维度（IP、用户名、用户 id 等）
     */
    public void check(String bucket, String key) {
        int limit = limitOf(bucket);
        if (!props.getRateLimit().isEnabled() || limit <= 0) {
            return;
        }
        long windowMs = props.getRateLimit().getWindowSeconds() * 1000L;
        long now = System.currentTimeMillis();
        Deque<Long> deque = buckets.computeIfAbsent(bucket + '|' + key, k -> new ArrayDeque<>());
        synchronized (deque) {
            while (!deque.isEmpty() && now - deque.peekFirst() > windowMs) {
                deque.pollFirst();
            }
            if (deque.size() >= limit) {
                long retryAfterMs = windowMs - (now - deque.peekFirst());
                int retryAfter = (int) Math.max(1, retryAfterMs / 1000);
                throw BizException.tooManyRequests(
                        "操作过于频繁，请 " + retryAfter + " 秒后再试", retryAfter);
            }
            deque.addLast(now);
        }
    }

    /** 清理过期桶，避免长时间运行内存增长（定时执行，防止唯一 IP/设备无限堆积） */
    @org.springframework.scheduling.annotation.Scheduled(
            fixedDelayString = "${app.rate-limit.clean-ms:600000}",
            initialDelayString = "${app.rate-limit.clean-ms:600000}")
    public void evictExpired() {
        long windowMs = props.getRateLimit().getWindowSeconds() * 1000L;
        long now = System.currentTimeMillis();
        buckets.entrySet().removeIf(entry -> {
            Deque<Long> deque = entry.getValue();
            synchronized (deque) {
                while (!deque.isEmpty() && now - deque.peekFirst() > windowMs) {
                    deque.pollFirst();
                }
                return deque.isEmpty();
            }
        });
    }

    private int limitOf(String bucket) {
        AppProperties.RateLimit cfg = props.getRateLimit();
        return switch (bucket) {
            case "login" -> cfg.getLoginPerWindow();
            case "register" -> cfg.getRegisterPerWindow();
            case "upload" -> cfg.getUploadPerWindow();
            case "ai-chat" -> cfg.getAiChatPerWindow();
            default -> 0;
        };
    }
}

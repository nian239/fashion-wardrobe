package com.example.fashion.common;

import com.example.fashion.config.AppProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Deque;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 滑动窗口限流：阈值内放行、超限返回 42900、可通过配置关闭。
 */
class RateLimiterTest {

    private AppProperties props;
    private RateLimiter limiter;

    @BeforeEach
    void setUp() {
        props = new AppProperties();
        props.getRateLimit().setEnabled(true);
        props.getRateLimit().setLoginPerWindow(3);
        props.getRateLimit().setWindowSeconds(300);
        limiter = new RateLimiter(props);
    }

    @Test
    @DisplayName("阈值内不触发限流")
    void withinLimitPasses() {
        limiter.check("login", "ip|user1");
        limiter.check("login", "ip|user1");
        limiter.check("login", "ip|user1");
    }

    @Test
    @DisplayName("超过阈值抛 42900")
    void overLimitThrows42900() {
        limiter.check("login", "ip|user1");
        limiter.check("login", "ip|user1");
        limiter.check("login", "ip|user1");
        BizException ex = assertThrows(BizException.class, () -> limiter.check("login", "ip|user1"));
        assertEquals(ErrorCode.TOO_MANY_REQUESTS, ex.getCode());
        assertTrue(ex.getRetryAfter() > 0, "应带 Retry-After 秒数");
    }

    @Test
    @DisplayName("不同限流键互不影响")
    void differentKeysIndependent() {
        limiter.check("login", "ip|user1");
        limiter.check("login", "ip|user1");
        limiter.check("login", "ip|user1");
        limiter.check("login", "ip|user2");
    }

    @Test
    @DisplayName("关闭开关后不再限流")
    void disabledNoLimit() {
        props.getRateLimit().setEnabled(false);
        for (int i = 0; i < 20; i++) {
            limiter.check("login", "ip|user1");
        }
    }

    @Test
    @DisplayName("定时清理可释放过期限流桶，避免长期内存增长")
    @SuppressWarnings("unchecked")
    void evictExpiredReleasesStaleBuckets() throws Exception {
        props.getRateLimit().setWindowSeconds(1);
        limiter.check("login", "ip|stale");

        Field field = RateLimiter.class.getDeclaredField("buckets");
        field.setAccessible(true);
        Map<String, Deque<Long>> buckets = (Map<String, Deque<Long>>) field.get(limiter);
        Deque<Long> stale = buckets.get("login|ip|stale");
        synchronized (stale) {
            stale.clear();
            stale.addLast(System.currentTimeMillis() - 5_000L);
        }

        limiter.evictExpired();

        assertTrue(buckets.isEmpty(), "过期桶应被清理");
        limiter.check("login", "ip|stale");
    }
}

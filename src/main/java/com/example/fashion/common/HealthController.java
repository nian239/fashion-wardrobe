package com.example.fashion.common;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 健康检查：/api/health 存活探针，/api/ready 就绪探针（含数据库连通性）。
 */
@RestController
@RequestMapping("/api")
public class HealthController {

    private final JdbcTemplate jdbcTemplate;

    public HealthController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping("/health")
    public R<Map<String, Object>> health() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("status", "UP");
        data.put("service", "fashion-wardrobe");
        data.put("time", java.time.LocalDateTime.now().toString());
        return R.ok(data);
    }

    @GetMapping("/ready")
    public R<Map<String, Object>> ready() {
        Map<String, Object> data = new LinkedHashMap<>();
        try {
            Integer one = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
            data.put("db", one != null && one == 1 ? "UP" : "DOWN");
            data.put("status", "READY");
        } catch (Exception ex) {
            data.put("db", "DOWN");
            data.put("status", "NOT_READY");
        }
        return R.ok(data);
    }
}

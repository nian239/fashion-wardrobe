package com.example.fashion.common;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 请求入口过滤器：
 * 1) 为每个请求生成 requestId 并写入 MDC / 响应头，贯穿所有日志；
 * 2) 请求结束时输出一行结构化 JSON 访问日志（不含请求体，避免记录密码等隐私数据）。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter {

    private static final Logger accessLog = LoggerFactory.getLogger("ACCESS");
    private static final ObjectMapper JSON = new ObjectMapper();
    public static final String HEADER = "X-Request-Id";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String requestId = request.getHeader(HEADER);
        if (requestId == null || requestId.isBlank()) {
            requestId = UUID.randomUUID().toString().substring(0, 8);
        }
        MDC.put("requestId", requestId);
        response.setHeader(HEADER, requestId);
        long start = System.currentTimeMillis();
        try {
            chain.doFilter(request, response);
        } finally {
            long cost = System.currentTimeMillis() - start;
            if (request.getRequestURI().startsWith("/api")) {
                Map<String, Object> line = new LinkedHashMap<>();
                line.put("ts", System.currentTimeMillis());
                line.put("level", "INFO");
                line.put("requestId", requestId);
                line.put("method", request.getMethod());
                line.put("path", request.getRequestURI());
                line.put("status", response.getStatus());
                line.put("costMs", cost);
                try {
                    accessLog.info(JSON.writeValueAsString(line));
                } catch (Exception ignore) {
                    accessLog.info("request path={} status={} costMs={}", line.get("path"), line.get("status"), cost);
                }
            }
            MDC.remove("requestId");
        }
    }
}

package com.example.fashion.common;

import com.example.fashion.idempotency.domain.IdempotencyRecord;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.util.ContentCachingResponseWrapper;

import java.nio.charset.StandardCharsets;

/**
 * 幂等拦截器：
 * 1) 命中已有 (scope, Idempotency-Key) → 直接回放首次响应，不再执行业务；
 * 2) 首次执行成功后记录响应体，供后续重试回放。
 * <p>
 * 只有显式带 {@code Idempotency-Key} 头的写请求参与，未带头的请求完全不受影响。
 */
@Component
public class IdempotencyInterceptor implements HandlerInterceptor {

    public static final String ATTR_REPLAY = "clo.idempotency.replay";
    public static final String ATTR_KEY = "clo.idempotency.key";
    public static final String ATTR_SCOPE = "clo.idempotency.scope";

    private final IdempotencyService idempotencyService;

    public IdempotencyInterceptor(IdempotencyService idempotencyService) {
        this.idempotencyService = idempotencyService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String key = request.getHeader(IdempotencyFilter.HEADER);
        if (key == null || key.isBlank() || !(handler instanceof HandlerMethod)) {
            return true;
        }
        String scope = scopeOf(request);
        request.setAttribute(ATTR_KEY, key);
        request.setAttribute(ATTR_SCOPE, scope);

        IdempotencyRecord exist = idempotencyService.find(scope, key);
        if (exist == null) {
            return true;
        }
        if (!exist.getEndpoint().equals(request.getRequestURI())) {
            throw BizException.conflict("同一幂等键不能用于不同接口，请更换 Idempotency-Key");
        }
        // 回放首次响应
        request.setAttribute(ATTR_REPLAY, Boolean.TRUE);
        response.setStatus(exist.getStatus() == null ? 200 : exist.getStatus());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        byte[] body = exist.getResponseBody() == null
                ? new byte[0] : exist.getResponseBody().getBytes(StandardCharsets.UTF_8);
        response.setContentLength(body.length);
        try {
            response.getOutputStream().write(body);
            response.flushBuffer();
        } catch (java.io.IOException ex) {
            throw new BizException("幂等响应回放失败");
        }
        return false;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        if (Boolean.TRUE.equals(request.getAttribute(ATTR_REPLAY))) {
            return;
        }
        String key = (String) request.getAttribute(ATTR_KEY);
        String scope = (String) request.getAttribute(ATTR_SCOPE);
        if (key == null || scope == null || !(handler instanceof HandlerMethod)) {
            return;
        }
        int status = response.getStatus();
        // 仅缓存成功响应：4xx/5xx 属于业务失败或临时故障，
        // 若一并回放会让客户端在条件变化后仍拿到旧的失败结果。
        if (status < 200 || status >= 300) {
            return;
        }
        String body = null;
        if (response instanceof ContentCachingResponseWrapper wrapper) {
            byte[] bytes = wrapper.getContentAsByteArray();
            if (bytes.length > 0) {
                body = new String(bytes, StandardCharsets.UTF_8);
            }
        }
        if (body == null) {
            return;
        }
        idempotencyService.save(scope, key, request.getRequestURI(), status, body);
    }

    private String scopeOf(HttpServletRequest request) {
        Long userId = UserContext.userId();
        if (userId != null) {
            return "u:" + userId;
        }
        return "ip:" + request.getRemoteAddr();
    }
}

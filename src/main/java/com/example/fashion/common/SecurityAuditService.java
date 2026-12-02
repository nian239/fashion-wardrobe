package com.example.fashion.common;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 安全审计日志。
 * <p>
 * 记录：登录失败、越权拒绝、退款、改价、角色/状态变更、上传与限流命中。
 * <b>纪律</b>：只记事件与关键 ID，绝不记录密码、令牌、API Key、完整请求体等敏感内容；
 * requestId 由 {@link RequestIdFilter} 写入 MDC，自动贯穿到每行日志。
 */
@Service
public class SecurityAuditService {

    private static final Logger audit = LoggerFactory.getLogger("SECURITY_AUDIT");
    private static final ObjectMapper JSON = new ObjectMapper();

    /**
     * 记录一条安全事件。
     * @param event 事件名（如 login_failed / access_denied / refund_approved）
     * @param fields 关键字段（值为 null 会被忽略；调用方不得放入敏感数据）
     */
    public void log(String event, Map<String, ?> fields) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("event", event);
        if (fields != null) {
            fields.forEach((k, v) -> {
                if (v != null) {
                    line.put(k, v);
                }
            });
        }
        try {
            audit.info(JSON.writeValueAsString(line));
        } catch (Exception ex) {
            audit.info("event={} fields={}", event, fields);
        }
    }

    /** 便捷方法：事件 + 交替的键值对 */
    public void log(String event, Object... keyValues) {
        Map<String, Object> fields = new LinkedHashMap<>();
        for (int i = 0; i + 1 < keyValues.length; i += 2) {
            fields.put(String.valueOf(keyValues[i]), keyValues[i + 1]);
        }
        log(event, fields);
    }
}

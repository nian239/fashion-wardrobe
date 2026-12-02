package com.example.fashion.common;

import com.example.fashion.idempotency.domain.IdempotencyRecord;
import com.example.fashion.idempotency.repository.IdempotencyRecordMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * 幂等服务：记录写操作的首个响应，重复请求直接回放。
 * <p>
 * 只有客户端显式带上 {@code Idempotency-Key} 头的写请求才会走这里，
 * 未带头的请求（curl 回归脚本等）行为完全不变。
 */
@Service
public class IdempotencyService {

    /** 幂等记录保留时长（小时），超期后可清理 */
    private static final int RETENTION_HOURS = 24;

    private final IdempotencyRecordMapper mapper;

    public IdempotencyService(IdempotencyRecordMapper mapper) {
        this.mapper = mapper;
    }

    /** 查找已存在的记录；没有则返回 null */
    public IdempotencyRecord find(String scope, String key) {
        try {
            return mapper.find(scope, key);
        } catch (RuntimeException ex) {
            // 幂等表异常不能阻断业务：查不到就当没有，重复提交风险由业务侧兜底
            return null;
        }
    }

    /**
     * 保存首次执行结果；并发下唯一键冲突时忽略（另一个请求已写入）。
     * @return true 表示成功保存
     */
    public boolean save(String scope, String key, String endpoint, int status, String body) {
        IdempotencyRecord record = new IdempotencyRecord();
        record.setScope(scope);
        record.setIdemKey(key);
        record.setEndpoint(endpoint);
        record.setStatus(status);
        record.setResponseBody(body);
        try {
            mapper.insert(record);
            return true;
        } catch (DuplicateKeyException ex) {
            return false;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    /** 清理过期记录 */
    public void evictExpired() {
        try {
            mapper.deleteExpired(LocalDateTime.now().minusHours(RETENTION_HOURS));
        } catch (RuntimeException ex) {
            // 忽略：清理失败不影响业务
        }
    }

    /** 定期清理：避免幂等表无限增长 */
    @org.springframework.scheduling.annotation.Scheduled(fixedDelayString = "${app.idempotency.clean-ms:600000}",
            initialDelayString = "${app.idempotency.clean-ms:600000}")
    public void scheduledCleanup() {
        evictExpired();
    }
}

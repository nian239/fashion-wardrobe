package com.example.fashion.idempotency.domain;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 幂等记录：同一 (scope, idemKey) 的写操作只真正执行一次，
 * 重复请求直接回放首次的响应体，避免"下单/退款/评价"因重试被重复提交。
 */
@Data
public class IdempotencyRecord {
    private Long id;
    /** 作用域：登录用户为 u:{userId}，游客为 ip:{ip} */
    private String scope;
    /** 客户端提交的 Idempotency-Key */
    private String idemKey;
    /** 目标接口（同一 key 不允许跨接口复用） */
    private String endpoint;
    /** 首次执行的 HTTP 状态码 */
    private Integer status;
    /** 首次执行的响应体（JSON 原文） */
    private String responseBody;
    private LocalDateTime createdAt;
}

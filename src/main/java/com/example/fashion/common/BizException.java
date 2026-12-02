package com.example.fashion.common;

/**
 * 业务异常：抛出后由全局异常处理器转换为标准响应，客户端永远看不到堆栈。
 */
public class BizException extends RuntimeException {

    private final int code;
    /** 限流等场景的 Retry-After 秒数，其余为 -1 */
    private final int retryAfter;

    public BizException(int code, String message) {
        this(code, message, -1);
    }

    public BizException(int code, String message, int retryAfter) {
        super(message);
        this.code = code;
        this.retryAfter = retryAfter;
    }

    public BizException(String message) {
        this(ErrorCode.BAD_REQUEST, message);
    }

    public int getCode() {
        return code;
    }

    public int getRetryAfter() {
        return retryAfter;
    }

    public static BizException notFound(String message) {
        return new BizException(ErrorCode.NOT_FOUND, message);
    }

    public static BizException forbidden(String message) {
        return new BizException(ErrorCode.FORBIDDEN, message);
    }

    public static BizException unauthorized(String message) {
        return new BizException(ErrorCode.UNAUTHORIZED, message);
    }

    public static BizException conflict(String message) {
        return new BizException(ErrorCode.CONFLICT, message);
    }

    /** 触发限流：HTTP 429 */
    public static BizException tooManyRequests(String message, int retryAfterSeconds) {
        return new BizException(ErrorCode.TOO_MANY_REQUESTS, message, retryAfterSeconds);
    }
}

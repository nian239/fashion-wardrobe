package com.example.fashion.common;

/**
 * 业务错误码：与 HTTP 状态码语义对齐，便于前端做统一映射。
 */
public final class ErrorCode {

    /** 成功 */
    public static final int OK = 0;
    /** 参数/业务校验失败 → HTTP 400 */
    public static final int BAD_REQUEST = 40000;
    /** 未登录或令牌失效 → HTTP 401 */
    public static final int UNAUTHORIZED = 40100;
    /** 无权限（角色不足或越权访问他人数据） → HTTP 403 */
    public static final int FORBIDDEN = 40300;
    /** 资源不存在 → HTTP 404 */
    public static final int NOT_FOUND = 40400;
    /** 状态冲突（库存不足、订单状态非法迁移、重复收藏） → HTTP 409 */
    public static final int CONFLICT = 40900;
    /** 触发限流 / 防爆破 → HTTP 429 */
    public static final int TOO_MANY_REQUESTS = 42900;
    /** 服务内部错误 → HTTP 500 */
    public static final int INTERNAL_ERROR = 50000;

    private ErrorCode() {
    }
}

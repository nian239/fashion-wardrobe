package com.example.fashion.common;

/**
 * 当前请求的调用者上下文（线程级）。
 * 登录用户：userId + role；游客：guestId（仅用于会话统计与登录后的数据合并）。
 * <p>
 * 衣橱/收藏已改为"登录用户专属的资产"，归属判定统一使用 {@link #OWNER_USER} + 登录 userId，
 * 不再存在 GUEST 归属的衣橱数据，因此这里只保留身份信息，不再提供 ownerType 推断。
 */
public final class UserContext {

    public static final String OWNER_USER = "USER";

    private static final ThreadLocal<Ctx> HOLDER = new ThreadLocal<>();

    private UserContext() {
    }

    public record Ctx(Long userId, String username, String role, String guestId) {
    }

    public static void set(Ctx ctx) {
        HOLDER.set(ctx);
    }

    public static Ctx get() {
        return HOLDER.get();
    }

    public static void clear() {
        HOLDER.remove();
    }

    public static Long userId() {
        Ctx ctx = HOLDER.get();
        return ctx == null ? null : ctx.userId();
    }

    public static String role() {
        Ctx ctx = HOLDER.get();
        return ctx == null ? null : ctx.role();
    }

    public static String guestId() {
        Ctx ctx = HOLDER.get();
        return ctx == null ? null : ctx.guestId();
    }

    public static boolean loggedIn() {
        return userId() != null;
    }

    /** 登录用户ID字符串（衣橱/收藏等资产表的 owner_id）；未登录直接抛 40100 */
    public static String requireOwnerId() {
        Long uid = userId();
        if (uid == null) {
            throw BizException.unauthorized("请先登录");
        }
        return String.valueOf(uid);
    }
}

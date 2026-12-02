package com.example.fashion.auth;

import com.example.fashion.common.BizException;
import com.example.fashion.common.ErrorCode;
import com.example.fashion.common.SecurityAuditService;
import com.example.fashion.common.UserContext;
import com.example.fashion.config.AppProperties;
import com.example.fashion.user.domain.User;
import com.example.fashion.user.repository.UserMapper;
import io.jsonwebtoken.Claims;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.time.Duration;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/**
 * 认证拦截器：
 * 1) 从 Authorization: Bearer 或 HttpOnly Cookie 取 JWT，解析出身份；
 * 2) 无 JWT 时读取/下发 guestId Cookie，游客因此可免登录使用衣帽间；
 * 3) 依据 @RequireAuth 做角色校验，越权与未登录分别返回 401/403。
 * <p>
 * <b>生产级加固</b>：
 * <ul>
 *   <li>角色实时取库：token 里的 role 只作提示，真正的判定以 user.role 为准，
 *       角色被降级/升级后旧 token 立即按新角色生效（防降级后仍越权）；</li>
 *   <li>令牌版本（token_version）：登出或强制下线后旧 token 立即失效；</li>
 *   <li>同源校验（CSRF 纵深防御）：写请求带 Origin/Referer 时必须命中白名单，
 *       无 Origin 的非浏览器客户端（curl 回归脚本）保持兼容；</li>
 *   <li>滑动续期：令牌剩余寿命低于阈值时自动换发新令牌。</li>
 * </ul>
 */
@Component
public class AuthInterceptor implements HandlerInterceptor {

    public static final String TOKEN_COOKIE = "fashion_token";
    public static final String GUEST_COOKIE = "guest_id";
    private static final Duration GUEST_TTL = Duration.ofDays(180);

    private final JwtService jwtService;
    private final UserMapper userMapper;
    private final AppProperties props;
    private final SecurityAuditService audit;

    public AuthInterceptor(JwtService jwtService, UserMapper userMapper, AppProperties props,
                           SecurityAuditService audit) {
        this.jwtService = jwtService;
        this.userMapper = userMapper;
        this.props = props;
        this.audit = audit;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }

        // CSRF 纵深防御：写请求必须同源（有 Origin/Referer 时严格白名单）
        verifySameOrigin(request);

        Long userId = null;
        String username = null;
        String role = null;
        User current = null;

        String token = resolveToken(request);
        if (token != null) {
            Claims claims = jwtService.parse(token);
            if (claims != null) {
                Long subject = Long.valueOf(claims.getSubject());
                current = userMapper.findById(subject);
                if (current != null) {
                    int dbVersion = current.getTokenVersion() == null ? 0 : current.getTokenVersion();
                    if (jwtService.versionOf(claims) != dbVersion) {
                        // 已登出 / 被强制下线：旧令牌立即失效
                        audit.log("token_revoked", "userId", subject, "path", request.getRequestURI());
                        current = null;
                    } else {
                        userId = current.getId();
                        username = current.getUsername();
                        // 角色实时取库：token 里的 role 只是提示
                        role = "DISABLED".equals(current.getStatus()) ? null : current.getRole();
                        // 生效角色取"更受限的一方"：
                        //   降级（库角色低于 token 角色）立即生效，旧 token 不再越权；
                        //   升级（库角色高于 token 角色）必须重新登录后才生效（保持既有语义）。
                        String tokenRole = claims.get("role", String.class);
                        role = moreRestrictive(role, tokenRole);

                    }
                }
            }
        }

        String guestId = readCookie(request, GUEST_COOKIE);
        if (guestId == null || guestId.isBlank()) {
            guestId = UUID.randomUUID().toString().replace("-", "");
            writeCookie(response, GUEST_COOKIE, guestId, GUEST_TTL, false);
        }

        UserContext.set(new UserContext.Ctx(userId, username, role, guestId));

        if (handler instanceof HandlerMethod method) {
            RequireAuth require = method.getMethodAnnotation(RequireAuth.class);
            if (require == null) {
                require = method.getBeanType().getAnnotation(RequireAuth.class);
            }
            if (require != null) {
                if (userId == null) {
                    throw BizException.unauthorized("请先登录");
                }
                // D-BUG-2：受保护接口回查账号状态，被禁用账号的旧 JWT 立即失效（不回查公开接口，登出仍可用）
                if (current == null || "DISABLED".equals(current.getStatus())) {
                    audit.log("access_denied", "userId", userId, "reason", "account_disabled",
                            "path", request.getRequestURI());
                    throw BizException.forbidden("账号已被停用，请重新登录或联系平台");
                }
                Role[] allowed = require.value();
                final String currentRole = role;
                if (allowed.length > 0 && Arrays.stream(allowed).noneMatch(r -> r.name().equals(currentRole))) {
                    audit.log("access_denied", "userId", userId, "role", currentRole,
                            "path", request.getRequestURI());
                    throw BizException.forbidden("无权限执行该操作");
                }
            }
        }

        // 滑动续期：接近过期时换发新令牌（用户无感，不影响任何现有断言）
        if (userId != null && current != null && token != null) {
            Claims claims = jwtService.parse(token);
            if (claims != null && jwtService.shouldRenew(claims)) {
                String renewed = jwtService.issue(userId, username, role,
                        current.getTokenVersion() == null ? 0 : current.getTokenVersion());
                writeTokenCookie(response, renewed);
            }
        }
        return true;
    }

    /**
     * 同源校验：写请求（POST/PUT/DELETE/PATCH）在带 Origin 或 Referer 时必须命中白名单。
     * 无 Origin/Referer 的非浏览器客户端（curl / 回归脚本）保持兼容，放行。
     */    private void verifySameOrigin(HttpServletRequest request) {
        if (!props.getCsrf().isEnabled()) {
            return;
        }
        String method = request.getMethod();
        boolean mutating = "POST".equals(method) || "PUT".equals(method)
                || "DELETE".equals(method) || "PATCH".equals(method);
        if (!mutating) {
            return;
        }
        String origin = request.getHeader("Origin");
        String referer = request.getHeader("Referer");
        if (origin == null || origin.isBlank()) {
            if (referer == null || referer.isBlank()) {
                return;   // 非浏览器客户端，放行
            }
            origin = originOf(referer);
        }
        if (origin == null || origin.isBlank()) {
            return;
        }
        if (isAllowedOrigin(origin, request)) {
            return;
        }
        audit.log("csrf_rejected", "origin", origin, "path", request.getRequestURI());
        throw BizException.forbidden("请求来源不被信任，已拒绝跨站写操作");
    }

    private boolean isAllowedOrigin(String origin, HttpServletRequest request) {
        // 同源：与当前请求的 Host 一致
        String host = request.getHeader("Host");
        if (host != null && !host.isBlank()) {
            String scheme = request.isSecure() ? "https" : "http";
            if (origin.equalsIgnoreCase(scheme + "://" + host)) {
                return true;
            }
        }
        Set<String> allowed = new LinkedHashSet<>(props.getCors().getAllowedOrigins());
        for (String candidate : allowed) {
            if (candidate != null && candidate.equalsIgnoreCase(origin)) {
                return true;
            }
        }
        return false;
    }

    private String originOf(String referer) {
        try {
            java.net.URI uri = java.net.URI.create(referer);
            if (uri.getScheme() == null || uri.getHost() == null) {
                return null;
            }
            int port = uri.getPort();
            return uri.getScheme() + "://" + uri.getHost() + (port > 0 ? ":" + port : "");
        } catch (RuntimeException ex) {
            return null;
        }
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        UserContext.clear();
    }

    /**
     * 取两个角色中权限更低的一个（USER &lt; MERCHANT &lt; ADMIN）。
     * 角色降级立刻生效；角色升级必须重新登录（与既有语义一致）。
     */
    private String moreRestrictive(String dbRole, String tokenRole) {
        if (dbRole == null || dbRole.isBlank()) {
            return null;
        }
        if (tokenRole == null || tokenRole.isBlank()) {
            return dbRole;
        }
        int db = privilegeOf(dbRole);
        int tk = privilegeOf(tokenRole);
        return db <= tk ? dbRole : tokenRole;
    }

    private int privilegeOf(String role) {
        switch (role) {
            case "ADMIN":
                return 3;
            case "MERCHANT":
                return 2;
            case "USER":
                return 1;
            default:
                return 0;
        }
    }

    private String resolveToken(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith("Bearer ")) {
            return header.substring(7).trim();
        }
        return readCookie(request, TOKEN_COOKIE);
    }

    public static String readCookie(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (name.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }

    public static void writeCookie(HttpServletResponse response, String name, String value, Duration ttl, boolean httpOnly) {
        ResponseCookie cookie = ResponseCookie.from(name, value)
                .path("/")
                .httpOnly(httpOnly)
                .sameSite("Lax")
                .maxAge(ttl)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    /** 写入登录令牌 Cookie（HttpOnly + SameSite + 可配置 Secure，maxAge 与 TTL 对齐） */
    public void writeTokenCookie(HttpServletResponse response, String token) {
        Duration ttl = Duration.ofMinutes(props.getJwt().getTtlMinutes());
        ResponseCookie cookie = ResponseCookie.from(TOKEN_COOKIE, token)
                .path("/")
                .httpOnly(true)
                .sameSite(props.getCookie().getSameSite())
                .secure(props.getCookie().isSecure())
                .maxAge(ttl)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    /**
     * 登录/注册/登出后轮换游客标识（R-07）：新身份不再复用之前的 guest_id，
     * 避免退出后以游客身份产生的数据被下一个登录者合并走。
     * 注意必须在 AuthService.login 完成旧 guestId 的数据合并之后调用。
     *
     * @return 写入 Cookie 的新 guestId
     */
    public static String rotateGuestCookie(HttpServletResponse response) {
        String newGuestId = UUID.randomUUID().toString().replace("-", "");
        writeCookie(response, GUEST_COOKIE, newGuestId, GUEST_TTL, false);
        return newGuestId;
    }

    public static void clearCookie(HttpServletResponse response, String name) {
        writeCookie(response, name, "", Duration.ZERO, true);
    }
}

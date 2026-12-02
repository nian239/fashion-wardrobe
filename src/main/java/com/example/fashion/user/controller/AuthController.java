package com.example.fashion.user.controller;

import com.example.fashion.auth.AuthInterceptor;
import com.example.fashion.auth.JwtService;
import com.example.fashion.auth.RequireAuth;
import com.example.fashion.common.R;
import com.example.fashion.common.RateLimiter;
import com.example.fashion.common.SecurityAuditService;
import com.example.fashion.common.UserContext;
import com.example.fashion.user.domain.User;
import com.example.fashion.user.repository.UserMapper;
import com.example.fashion.user.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 认证入口：注册 / 登录 / 登出 / 当前用户。
 * 令牌同时写入 HttpOnly Cookie（前端 JS 无法读取，规避 XSS 窃取）与响应体（便于接口调试）。
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final JwtService jwtService;
    private final UserMapper userMapper;
    private final AuthInterceptor authInterceptor;
    private final RateLimiter rateLimiter;
    private final SecurityAuditService audit;

    public AuthController(AuthService authService, JwtService jwtService, UserMapper userMapper,
                          AuthInterceptor authInterceptor, RateLimiter rateLimiter, SecurityAuditService audit) {
        this.authService = authService;
        this.jwtService = jwtService;
        this.userMapper = userMapper;
        this.authInterceptor = authInterceptor;
        this.rateLimiter = rateLimiter;
        this.audit = audit;
    }

    public record RegisterReq(
            @NotBlank @Size(min = 3, max = 20) String username,
            @NotBlank @Size(min = 6, max = 32) String password,
            String nickname,
            String phone) {
    }

    public record LoginReq(@NotBlank String username, @NotBlank String password) {
    }

    @PostMapping("/register")
    public R<Map<String, Object>> register(@Valid @RequestBody RegisterReq req,
                                           HttpServletResponse response, HttpServletRequest request) {
        rateLimiter.check("register", clientIp(request));
        Map<String, Object> data = authService.register(req.username(), req.password(), req.nickname(), req.phone());
        authInterceptor.writeTokenCookie(response, (String) data.get("token"));
        // 注册即登录：旧游客标识随认证身份作废（R-07）
        AuthInterceptor.rotateGuestCookie(response);
        return R.ok(data);
    }

    @PostMapping("/login")
    public R<Map<String, Object>> login(@Valid @RequestBody LoginReq req,
                                        HttpServletResponse response, HttpServletRequest request) {
        // 防爆破：按 IP + 用户名双维度滑动窗口限流
        rateLimiter.check("login", clientIp(request) + '|' + req.username());
        Map<String, Object> data;
        try {
            // 先用请求里的旧 guestId 完成合并，再轮换 Cookie，保证"游客加购→登录合并"链路不受影响
            data = authService.login(req.username(), req.password(), UserContext.guestId());
        } catch (RuntimeException ex) {
            audit.log("login_failed", "username", req.username(), "ip", clientIp(request),
                    "reason", ex.getMessage());
            throw ex;
        }
        authInterceptor.writeTokenCookie(response, (String) data.get("token"));
        AuthInterceptor.rotateGuestCookie(response);
        return R.ok(data);
    }

    @PostMapping("/logout")
    public R<Void> logout(HttpServletResponse response) {
        // 只清 Cookie 不够：递增令牌版本，让已签发的旧 JWT 立即失效
        authService.logout(UserContext.userId());
        AuthInterceptor.clearCookie(response, AuthInterceptor.TOKEN_COOKIE);
        // 登出同样轮换：下一个使用者不会继承上一人的游客会话（R-07）
        AuthInterceptor.rotateGuestCookie(response);
        return R.ok();
    }

    @GetMapping("/me")
    @RequireAuth
    public R<Map<String, Object>> me() {
        User user = userMapper.findById(UserContext.userId());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("user", authService.toView(user));
        data.put("guestId", UserContext.guestId());
        return R.ok(data);
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            int comma = forwarded.indexOf(',');
            return comma > 0 ? forwarded.substring(0, comma).trim() : forwarded.trim();
        }
        String real = request.getHeader("X-Real-IP");
        if (real != null && !real.isBlank()) {
            return real.trim();
        }
        return request.getRemoteAddr();
    }
}

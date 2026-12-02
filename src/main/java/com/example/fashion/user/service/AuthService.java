package com.example.fashion.user.service;

import com.example.fashion.auth.JwtService;
import com.example.fashion.auth.Role;
import com.example.fashion.common.BizException;
import com.example.fashion.user.domain.User;
import com.example.fashion.user.repository.UserMapper;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class AuthService {

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final GuestService guestService;

    public AuthService(UserMapper userMapper, PasswordEncoder passwordEncoder,
                       JwtService jwtService, GuestService guestService) {
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.guestService = guestService;
    }

    @Transactional
    public Map<String, Object> register(String username, String rawPassword, String nickname, String phone) {
        String name = username == null ? "" : username.trim();
        if (name.length() < 3 || name.length() > 20) {
            throw new BizException("用户名长度需在 3-20 个字符之间");
        }
        if (rawPassword == null || rawPassword.length() < 6) {
            throw new BizException("密码至少 6 位");
        }
        if (userMapper.findByUsername(name) != null) {
            throw BizException.conflict("该用户名已被注册");
        }
        User user = new User();
        user.setUsername(name);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setNickname(nickname == null || nickname.isBlank() ? name : nickname);
        user.setPhone(phone);
        user.setRole(Role.USER.name());
        user.setStatus("ENABLED");
        userMapper.insert(user);
        return buildLoginResult(user);
    }

    @Transactional
    public Map<String, Object> login(String username, String rawPassword, String guestId) {
        User user = userMapper.findByUsername(username == null ? "" : username.trim());
        // 统一错误文案，避免账号枚举
        if (user == null || !passwordEncoder.matches(rawPassword == null ? "" : rawPassword, user.getPasswordHash())) {
            throw new BizException("用户名或密码错误");
        }
        if ("DISABLED".equals(user.getStatus())) {
            throw BizException.forbidden("该账号已被禁用，请联系管理员");
        }
        Map<String, Object> result = buildLoginResult(user);
        // 登录后自动合并游客数据（房间 / 双收藏 / 搭配），避免用户重复搭建
        if (guestId != null && !guestId.isBlank()) {
            result.put("merged", guestService.merge(guestId, user.getId()));
        }
        return result;
    }

    private Map<String, Object> buildLoginResult(User user) {
        String token = jwtService.issue(user.getId(), user.getUsername(), user.getRole(),
                user.getTokenVersion() == null ? 0 : user.getTokenVersion());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("token", token);
        data.put("user", toView(user));
        return data;
    }

    /**
     * 登出：递增用户令牌版本，令该用户此前签发的所有 JWT 立即失效
     * （只清 Cookie 是不够的，Cookie 被复制后仍可继续使用）。
     */
    @Transactional
    public void logout(Long userId) {
        if (userId == null) {
            return;
        }
        userMapper.incrementTokenVersion(userId);
    }

    public Map<String, Object> toView(User user) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", user.getId());
        view.put("username", user.getUsername());
        view.put("nickname", user.getNickname());
        view.put("avatarUrl", user.getAvatarUrl());
        view.put("phone", user.getPhone());
        view.put("role", user.getRole());
        view.put("status", user.getStatus());
        return view;
    }
}

package com.example.fashion.user.controller;

import com.example.fashion.auth.RequireAuth;
import com.example.fashion.auth.Role;
import com.example.fashion.common.R;
import com.example.fashion.common.RateLimiter;
import com.example.fashion.common.UploadService;
import com.example.fashion.common.UserContext;
import com.example.fashion.user.domain.BodyProfile;
import com.example.fashion.user.domain.User;
import com.example.fashion.user.repository.UserMapper;
import com.example.fashion.user.service.AuthService;
import com.example.fashion.user.service.BodyProfileService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.util.Map;

/**
 * 个人中心：身材档案读写（仅 USER）+ 基础信息修改（任意已登录角色）。
 * 一律以登录态 userId 定位数据，杜绝通过请求参数读取他人档案。
 * <p>
 * 身材档案属于"个人资产"，只有普通用户拥有：游客 40100，商家/管理员 40300。
 * 全项目唯一允许的裸 @RequireAuth 是 PUT /profile（所有角色都能改自己的昵称/手机号）。
 */
@RestController
@RequestMapping("/api/user")
public class UserController {

    private final BodyProfileService bodyProfileService;
    private final UserMapper userMapper;
    private final AuthService authService;
    private final UploadService uploadService;
    private final RateLimiter rateLimiter;

    public UserController(BodyProfileService bodyProfileService, UserMapper userMapper, AuthService authService,
                          UploadService uploadService, RateLimiter rateLimiter) {
        this.bodyProfileService = bodyProfileService;
        this.userMapper = userMapper;
        this.authService = authService;
        this.uploadService = uploadService;
        this.rateLimiter = rateLimiter;
    }

    public record BodyProfileReq(
            @DecimalMin("120") @DecimalMax("220") BigDecimal height,
            @DecimalMin("30") @DecimalMax("150") BigDecimal weight,
            @DecimalMin("60") @DecimalMax("140") BigDecimal bust,
            @DecimalMin("45") @DecimalMax("140") BigDecimal waist,
            @DecimalMin("60") @DecimalMax("150") BigDecimal hip,
            @DecimalMin("28") @DecimalMax("60") BigDecimal shoulder,
            String bodyType,
            String fitPreference) {
    }

    public record ProfileReq(@Size(max = 40) String nickname,
                              @Pattern(regexp = "^$|^1[3-9]\\d{9}$", message = "手机号格式不正确（应为 11 位数字）") String phone) {
    }

    @GetMapping("/body-profile")
    @RequireAuth(Role.USER)
    public R<Map<String, Object>> getBodyProfile() {
        return R.ok(bodyProfileService.get(UserContext.userId()));
    }

    @PutMapping("/body-profile")
    @RequireAuth(Role.USER)
    public R<Map<String, Object>> saveBodyProfile(@Valid @RequestBody BodyProfileReq req) {
        BodyProfile profile = new BodyProfile();
        profile.setHeight(req.height());
        profile.setWeight(req.weight());
        profile.setBust(req.bust());
        profile.setWaist(req.waist());
        profile.setHip(req.hip());
        profile.setShoulder(req.shoulder());
        profile.setBodyType(req.bodyType());
        profile.setFitPreference(req.fitPreference());
        return R.ok(bodyProfileService.save(UserContext.userId(), profile));
    }

    @PutMapping("/profile")
    @RequireAuth
    public R<Map<String, Object>> updateProfile(@Valid @RequestBody ProfileReq req) {
        userMapper.updateProfile(UserContext.userId(), req.nickname(), req.phone());
        User user = userMapper.findById(UserContext.userId());
        return R.ok(Map.of("user", authService.toView(user)));
    }

    /** 头像上传：复用图片上传的魔数校验与限流，评价卡片会读取该地址 */
    @PostMapping("/avatar")
    @RequireAuth
    public R<Map<String, Object>> updateAvatar(@RequestParam("file") MultipartFile file) {
        rateLimiter.check("upload", String.valueOf(UserContext.userId()));
        String url = uploadService.save(file);
        userMapper.updateAvatar(UserContext.userId(), url);
        return R.ok(Map.of("url", url, "user", authService.toView(userMapper.findById(UserContext.userId()))));
    }
}

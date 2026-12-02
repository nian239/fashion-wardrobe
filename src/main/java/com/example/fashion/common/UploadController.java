package com.example.fashion.common;

import com.example.fashion.auth.RequireAuth;
import com.example.fashion.auth.Role;
import com.example.fashion.common.UserContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

/**
 * 图片上传：按用途区分角色（不再是一个裸 @RequireAuth）。
 * <ul>
 *   <li>{@code POST /api/upload}：multipart，MERCHANT / ADMIN —— 商品图与平台配置图；</li>
 *   <li>{@code POST /api/upload/base64}：USER —— 衣物图、评价晒单图、搭配预览图；</li>
 *   <li>{@code POST /api/upload/video}：USER —— 买家秀视频（mp4/webm/mov，≤20MB）。</li>
 * </ul>
 * 游客一律 40100；所有上传按用户限流，图片只接受 JPEG/PNG/GIF/WebP（按魔数校验，拒绝 SVG），
 * 视频只接受 mp4/webm/mov（同样按魔数校验）。
 */
@RestController
@RequestMapping("/api/upload")
public class UploadController {

    private final UploadService uploadService;
    private final RateLimiter rateLimiter;

    public UploadController(UploadService uploadService, RateLimiter rateLimiter) {
        this.uploadService = uploadService;
        this.rateLimiter = rateLimiter;
    }

    public record DataUrlReq(@NotBlank @Size(max = 12 * 1024 * 1024) String dataUrl) {
    }

    @PostMapping
    @RequireAuth({Role.MERCHANT, Role.ADMIN})
    public R<Map<String, Object>> upload(@RequestParam("file") MultipartFile file) {
        rateLimiter.check("upload", uploadScope());
        return R.ok(Map.of("url", uploadService.save(file)));
    }

    @PostMapping("/base64")
    @RequireAuth(Role.USER)
    public R<Map<String, Object>> uploadBase64(@Valid @RequestBody DataUrlReq req) {
        rateLimiter.check("upload", uploadScope());
        return R.ok(Map.of("url", uploadService.saveDataUrl(req.dataUrl())));
    }

    /** 买家秀视频：与图片共用上传限流桶，防止单次大文件刷接口 */
    @PostMapping("/video")
    @RequireAuth(Role.USER)
    public R<Map<String, Object>> uploadVideo(@RequestParam("file") MultipartFile file) {
        rateLimiter.check("upload", uploadScope());
        return R.ok(Map.of("url", uploadService.saveVideo(file)));
    }

    private String uploadScope() {
        Long userId = UserContext.userId();
        return userId == null ? "anon" : String.valueOf(userId);
    }
}

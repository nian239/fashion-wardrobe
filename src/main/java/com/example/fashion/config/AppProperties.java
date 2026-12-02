package com.example.fashion.config;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.ArrayList;
import java.util.List;

/**
 * 集中配置：全部来自环境变量/application.yml，启动时由 @Validated 校验，缺失即快速失败。
 */
@Validated
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    /** 本地图片存储目录，对外通过 /upload/** 映射 */
    @NotBlank
    private String uploadDir = "./data/upload";

    private final Jwt jwt = new Jwt();
    private final Cors cors = new Cors();
    private final Cookie cookie = new Cookie();
    private final Csrf csrf = new Csrf();
    private final RateLimit rateLimit = new RateLimit();
    private final Ai ai = new Ai();

    public static class Jwt {
        @NotBlank
        private String secret;
        @Min(5)
        private long ttlMinutes = 120;
        /** 滑动续期阈值：剩余寿命比例低于该值时自动换发新令牌 */
        private double renewThresholdRatio = 0.34;
        @NotBlank
        private String issuer = "fashion-wardrobe";

        public String getSecret() {
            return secret;
        }

        public void setSecret(String secret) {
            this.secret = secret;
        }

        public long getTtlMinutes() {
            return ttlMinutes;
        }

        public void setTtlMinutes(long ttlMinutes) {
            this.ttlMinutes = ttlMinutes;
        }

        public double getRenewThresholdRatio() {
            return renewThresholdRatio;
        }

        public void setRenewThresholdRatio(double renewThresholdRatio) {
            this.renewThresholdRatio = renewThresholdRatio;
        }

        public String getIssuer() {
            return issuer;
        }

        public void setIssuer(String issuer) {
            this.issuer = issuer;
        }
    }

    public static class Cors {
        /** 显式来源白名单，禁用通配符 */
        private List<String> allowedOrigins = new ArrayList<>();

        public List<String> getAllowedOrigins() {
            return allowedOrigins;
        }

        public void setAllowedOrigins(List<String> allowedOrigins) {
            this.allowedOrigins = allowedOrigins;
        }
    }

    /** Cookie 安全属性：生产 HTTPS 置 secure=true */
    public static class Cookie {
        private boolean secure = false;
        private String sameSite = "Lax";

        public boolean isSecure() {
            return secure;
        }

        public void setSecure(boolean secure) {
            this.secure = secure;
        }

        public String getSameSite() {
            return sameSite;
        }

        public void setSameSite(String sameSite) {
            this.sameSite = sameSite;
        }
    }

    /** 同源校验（CSRF 纵深防御） */
    public static class Csrf {
        private boolean enabled = true;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }
    }

    /** 滑动窗口限流 */
    public static class RateLimit {
        private boolean enabled = true;
        private int loginPerWindow = 60;
        private int registerPerWindow = 30;
        private int uploadPerWindow = 60;
        private int aiChatPerWindow = 40;
        private int windowSeconds = 300;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public int getLoginPerWindow() {
            return loginPerWindow;
        }

        public void setLoginPerWindow(int loginPerWindow) {
            this.loginPerWindow = loginPerWindow;
        }

        public int getRegisterPerWindow() {
            return registerPerWindow;
        }

        public void setRegisterPerWindow(int registerPerWindow) {
            this.registerPerWindow = registerPerWindow;
        }

        public int getUploadPerWindow() {
            return uploadPerWindow;
        }

        public void setUploadPerWindow(int uploadPerWindow) {
            this.uploadPerWindow = uploadPerWindow;
        }

        public int getAiChatPerWindow() {
            return aiChatPerWindow;
        }

        public void setAiChatPerWindow(int aiChatPerWindow) {
            this.aiChatPerWindow = aiChatPerWindow;
        }

        public int getWindowSeconds() {
            return windowSeconds;
        }

        public void setWindowSeconds(int windowSeconds) {
            this.windowSeconds = windowSeconds;
        }
    }

    /** AI 相关开关 */
    public static class Ai {
        /** true：缺 DEEPSEEK_API_KEY 时启动直接失败 */
        private boolean requireKey = false;

        public boolean isRequireKey() {
            return requireKey;
        }

        public void setRequireKey(boolean requireKey) {
            this.requireKey = requireKey;
        }
    }

    public String getUploadDir() {
        return uploadDir;
    }

    public void setUploadDir(String uploadDir) {
        this.uploadDir = uploadDir;
    }

    public Jwt getJwt() {
        return jwt;
    }

    public Cors getCors() {
        return cors;
    }

    public Cookie getCookie() {
        return cookie;
    }

    public Csrf getCsrf() {
        return csrf;
    }

    public RateLimit getRateLimit() {
        return rateLimit;
    }

    public Ai getAi() {
        return ai;
    }
}

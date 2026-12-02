package com.example.fashion.auth;

import com.example.fashion.common.BizException;
import com.example.fashion.config.AppProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;

/**
 * 自写 JWT：HS256 对称签名，短期访问令牌。
 * 令牌只承载 userId / username / role，不含任何隐私字段。
 */
@Component
public class JwtService {

    private static final Logger log = LoggerFactory.getLogger(JwtService.class);

    private final AppProperties props;
    private final SecretKey key;

    public JwtService(AppProperties props) {
        this.props = props;
        byte[] secret = props.getJwt().getSecret().getBytes(StandardCharsets.UTF_8);
        if (secret.length < 32) {
            // 启动期快速失败：密钥过短直接拒绝启动，避免线上弱密钥
            throw new IllegalStateException("app.jwt.secret 长度必须不少于 32 字节（当前 " + secret.length + "）");
        }
        this.key = Keys.hmacShaKeyFor(secret);
    }

    public String issue(Long userId, String username, String role) {
        return issue(userId, username, role, 0);
    }

    /**
     * 签发令牌：载荷只含 userId / username / role / 令牌版本号，不含任何隐私字段。
     *
     * @param tokenVersion 当前用户的令牌版本（登出后自增，令旧令牌立即失效）
     */
    public String issue(Long userId, String username, String role, int tokenVersion) {
        Instant now = Instant.now();
        Instant exp = now.plus(props.getJwt().getTtlMinutes(), ChronoUnit.MINUTES);
        return Jwts.builder()
                .issuer(props.getJwt().getIssuer())
                .subject(String.valueOf(userId))
                .claim("username", username)
                .claim("role", role)
                .claim("ver", tokenVersion)
                .issuedAt(Date.from(now))
                .expiration(Date.from(exp))
                .signWith(key)
                .compact();
    }

    /**
     * 判断令牌是否接近过期、需要滑动续期。
     * @param claims 已解析的令牌载荷
     * @return true 表示剩余寿命低于阈值，应换发新令牌
     */
    public boolean shouldRenew(Claims claims) {
        if (claims == null || claims.getExpiration() == null) {
            return false;
        }
        double ratio = props.getJwt().getRenewThresholdRatio();
        if (ratio <= 0 || ratio >= 1) {
            return false;
        }
        long ttlMs = props.getJwt().getTtlMinutes() * 60_000L;
        long remainMs = claims.getExpiration().getTime() - System.currentTimeMillis();
        return remainMs > 0 && remainMs < (long) (ttlMs * ratio);
    }

    /** 读取令牌中的版本号；老令牌（无 ver）按 0 处理 */
    public int versionOf(Claims claims) {
        if (claims == null) {
            return 0;
        }
        Object ver = claims.get("ver");
        if (ver instanceof Number number) {
            return number.intValue();
        }
        return 0;
    }

    /**
     * 解析并校验令牌；失败返回 null（由拦截器决定放行策略）。
     */
    public Claims parse(String token) {
        try {
            return Jwts.parser()
                    .verifyWith(key)
                    .requireIssuer(props.getJwt().getIssuer())
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
        } catch (JwtException | IllegalArgumentException ex) {
            log.debug("jwt_invalid reason={}", ex.getMessage());
            return null;
        }
    }

    public Claims requireValid(String token) {
        Claims claims = parse(token);
        if (claims == null) {
            throw BizException.unauthorized("登录状态已失效，请重新登录");
        }
        return claims;
    }
}

package com.pixroom.common.auth;

import com.pixroom.common.config.AppProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Date;
import java.util.UUID;

/**
 * 签发/解析 HttpOnly Cookie 中的 JWT。密钥只从配置注入，仓库不含生产密钥。
 */
@Component
public class JwtService {

    private final SecretKey key;
    private final Duration ttl;

    public JwtService(AppProperties properties) {
        String secret = properties.jwtSecret() == null ? "" : properties.jwtSecret().trim();
        if (secret.isEmpty()) {
            // 开发兜底：进程内随机密钥，重启后需重新登录；生产由 ProdGuard 拒绝空密钥。
            this.key = Keys.hmacShaKeyFor(UUID.randomUUID().toString().repeat(2).getBytes(StandardCharsets.UTF_8));
        } else {
            this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        }
        this.ttl = Duration.ofDays(Math.max(1, properties.jwtDays()));
    }

    public String generate(long userId, String role, int authVersion) {
        Date now = new Date();
        return Jwts.builder()
                .subject(String.valueOf(userId))
                .claim("role", role)
                .claim("authVersion", authVersion)
                .issuedAt(now)
                .expiration(new Date(now.getTime() + ttl.toMillis()))
                .signWith(key)
                .compact();
    }

    public Claims parse(String token) {
        return Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
    }

    public long ttlSeconds() {
        return ttl.toSeconds();
    }
}

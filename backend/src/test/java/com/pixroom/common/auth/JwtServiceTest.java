package com.pixroom.common.auth;

import com.pixroom.common.config.AppProperties;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class JwtServiceTest {

    private AppProperties properties(String secret) {
        return new AppProperties("http://127.0.0.1:5173", secret, secret, 7, "./data/uploads", 5 * 1024 * 1024);
    }

    @Test
    void generatesAndParsesToken() {
        JwtService service = new JwtService(properties("0123456789abcdef0123456789abcdef"));
        String token = service.generate(42L, "ADMIN", 2);
        Claims claims = service.parse(token);
        assertEquals("42", claims.getSubject());
        assertEquals("ADMIN", claims.get("role"));
        assertEquals(2, claims.get("authVersion", Integer.class));
        assertTrue(service.ttlSeconds() > 0);
    }

    @Test
    void rejectsTamperedToken() {
        JwtService service = new JwtService(properties("0123456789abcdef0123456789abcdef"));
        String token = service.generate(1L, "USER", 0);
        assertThrows(Exception.class, () -> service.parse(token + "x"));
    }

    @Test
    void emptySecretFallsBackToRandomKey() {
        JwtService first = new JwtService(properties(""));
        String token = first.generate(1L, "USER", 0);
        assertNotNull(first.parse(token));
    }
}

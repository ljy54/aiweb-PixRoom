package com.pixroom.common.auth;

import com.pixroom.common.config.AppProperties;
import com.pixroom.common.exception.ApiException;
import com.pixroom.user.entity.AppUser;
import com.pixroom.user.mapper.UserMapper;
import io.jsonwebtoken.Claims;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Set;

/**
 * 轻量登录拦截器：解析 HttpOnly Cookie 中的 JWT，实时核对账号状态；
 * 写请求校验 Origin，降低 CSRF 风险；管理接口使用 @AdminOnly 双重校验。
 */
@Component
public class AuthInterceptor implements HandlerInterceptor {

    public static final String COOKIE_NAME = "pixroom_token";

    private final JwtService jwtService;
    private final UserMapper userMapper;
    private final Set<String> allowedOrigins;

    public AuthInterceptor(JwtService jwtService, UserMapper userMapper, AppProperties properties) {
        this.jwtService = jwtService;
        this.userMapper = userMapper;
        Set<String> origins = new java.util.HashSet<>();
        origins.add(properties.origin().replaceAll("/+$", ""));
        origins.add("http://127.0.0.1:5173");
        origins.add("http://localhost:5173");
        this.allowedOrigins = Set.copyOf(origins);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (HttpMethod.OPTIONS.matches(request.getMethod())) {
            return true;
        }
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }

        verifyOrigin(request);

        boolean isPublic = hasAnnotation(handlerMethod, PublicApi.class);
        Long userId = null;
        String role = null;

        String token = readToken(request);
        if (token != null) {
            try {
                Claims claims = jwtService.parse(token);
                AppUser user = userMapper.selectById(Long.valueOf(claims.getSubject()));
                Integer authVersion = claims.get("authVersion", Integer.class);
                if (user != null && user.isActive() && user.getAuthVersion() == (authVersion == null ? 0 : authVersion)) {
                    userId = user.getId();
                    role = user.getRole();
                    request.setAttribute("userId", user.getId());
                    request.setAttribute("role", user.getRole());
                    request.setAttribute("currentUser", user);
                }
            } catch (Exception ignored) {
                // token 过期或签名失败：按未登录处理
            }
        }

        if (userId == null && !isPublic) {
            throw ApiException.unauthorized();
        }

        if (hasAnnotation(handlerMethod, AdminOnly.class)) {
            if (userId == null) {
                throw ApiException.unauthorized();
            }
            if (!"ADMIN".equals(role)) {
                throw ApiException.forbidden();
            }
        }
        return true;
    }

    private void verifyOrigin(HttpServletRequest request) {
        String method = request.getMethod();
        if ("GET".equals(method) || "HEAD".equals(method) || "OPTIONS".equals(method)) {
            return;
        }
        String origin = request.getHeader("Origin");
        if (origin == null || origin.isBlank()) {
            return;
        }
        String normalized = origin.replaceAll("/+$", "");
        // 同源请求始终允许：单 JAR 部署可能运行在任意端口/域名
        String selfOrigin = request.getScheme() + "://" + request.getServerName();
        int port = request.getServerPort();
        if (port != 80 && port != 443) {
            selfOrigin += ":" + port;
        }
        if (!allowedOrigins.contains(normalized) && !selfOrigin.equals(normalized)) {
            throw ApiException.forbidden();
        }
    }

    private String readToken(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (COOKIE_NAME.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }

    private boolean hasAnnotation(HandlerMethod method, Class<? extends java.lang.annotation.Annotation> type) {
        return method.getMethodAnnotation(type) != null
                || method.getBeanType().getAnnotation(type) != null;
    }
}

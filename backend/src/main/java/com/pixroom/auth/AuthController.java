package com.pixroom.auth;

import com.pixroom.auth.dto.LoginRequest;
import com.pixroom.auth.dto.RegisterRequest;
import com.pixroom.common.api.Result;
import com.pixroom.common.auth.PublicApi;
import com.pixroom.user.entity.AppUser;
import com.pixroom.user.vo.UserVO;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PublicApi
    @PostMapping("/register")
    public Result<UserVO> register(@Valid @RequestBody RegisterRequest request,
                                   HttpServletRequest httpRequest,
                                   HttpServletResponse response) {
        return Result.ok(authService.register(request, clientIp(httpRequest), response));
    }

    @PublicApi
    @PostMapping("/login")
    public Result<UserVO> login(@Valid @RequestBody LoginRequest request,
                                HttpServletRequest httpRequest,
                                HttpServletResponse response) {
        return Result.ok(authService.login(request, clientIp(httpRequest), response));
    }

    @PostMapping("/logout")
    public Result<Void> logout(HttpServletResponse response) {
        authService.logout(response);
        return Result.ok();
    }

    @GetMapping("/me")
    public Result<UserVO> me(@RequestAttribute("currentUser") AppUser user) {
        return Result.ok(UserVO.from(user));
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}

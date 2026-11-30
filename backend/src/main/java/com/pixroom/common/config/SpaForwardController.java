package com.pixroom.common.config;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * SPA 深链接回退到 index.html；/api、/media、/assets 不在此列，未知 API 仍返回 JSON 404。
 */
@Controller
public class SpaForwardController {

    @GetMapping({
            "/", "/room", "/studio", "/studio/{id}", "/explore", "/post/{id}",
            "/pet", "/album", "/me", "/admin", "/login", "/register", "/404", "/guide",
            "/forgot-password", "/reset-password", "/verify-recovery-email"
    })
    public String forward() {
        return "forward:/index.html";
    }
}

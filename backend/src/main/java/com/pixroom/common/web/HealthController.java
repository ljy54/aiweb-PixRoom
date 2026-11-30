package com.pixroom.common.web;

import com.pixroom.common.api.Result;
import com.pixroom.common.auth.PublicApi;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.Map;

@RestController
public class HealthController {

    @PublicApi
    @GetMapping("/api/health")
    public Result<Map<String, Object>> health() {
        return Result.ok(Map.of("status", "UP", "time", LocalDateTime.now().toString()));
    }
}

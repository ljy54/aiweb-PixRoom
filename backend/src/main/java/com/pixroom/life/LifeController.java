package com.pixroom.life;

import com.pixroom.common.api.Result;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 生活状态与用户控制。所有 userId 来自登录态；客户端不能提交计划、步骤或完成的“事实”。
 */
@RestController
@RequestMapping("/api/pet")
public class LifeController {

    /**
     * 所有字段可选：只改档位时不要携带 enabled，避免重放暂停/恢复的副作用；
     * 旧客户端继续发完整 {enabled, backgroundWindowHours} 完全兼容。
     */
    public record SettingsRequest(@Min(0) @Max(168) Integer backgroundWindowHours,
                                  Boolean enabled,
                                  LifeActivityLevel activityLevel) {
    }

    public record LifeRequest(@NotBlank @Size(max = 160) String request) {
    }

    private final LifeStateService stateService;
    private final LifeCoordinator coordinator;

    public LifeController(LifeStateService stateService, LifeCoordinator coordinator) {
        this.stateService = stateService;
        this.coordinator = coordinator;
    }

    @GetMapping("/life-state")
    public Result<LifeStateService.LifeStateVO> state(@RequestAttribute("userId") Long userId) {
        return Result.ok(stateService.state(userId));
    }

    @PutMapping("/autonomy-settings")
    public Result<LifeStateService.LifeStateVO> settings(@RequestAttribute("userId") Long userId,
                                                         @Valid @RequestBody SettingsRequest request) {
        coordinator.updateSettings(userId, request.enabled(), request.backgroundWindowHours(),
                request.activityLevel());
        return Result.ok(stateService.state(userId));
    }

    @PostMapping("/plans/{id}/cancel")
    public Result<LifeStateService.LifeStateVO> cancel(@RequestAttribute("userId") Long userId,
                                                       @PathVariable("id") Long id) {
        coordinator.cancel(userId, id);
        return Result.ok(stateService.state(userId));
    }

    /** 用户的明确请求进入同一条规划通道；返回后异步产生计划，不在 HTTP 请求里等待模型。 */
    @PostMapping("/life/request")
    public Result<LifeStateService.LifeStateVO> request(@RequestAttribute("userId") Long userId,
                                                        @Valid @RequestBody LifeRequest request) {
        coordinator.request(userId, request.request().trim());
        return Result.ok(stateService.state(userId));
    }
}

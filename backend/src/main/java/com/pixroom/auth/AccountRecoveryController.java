package com.pixroom.auth;

import com.pixroom.common.api.Result;
import com.pixroom.common.auth.PublicApi;
import com.pixroom.user.entity.AppUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
class AccountRecoveryController {
    private static final String TOKEN_FORMAT = "[A-Za-z0-9_-]{43}";
    private final AccountRecoveryService recovery;
    private final AuthService auth;

    AccountRecoveryController(AccountRecoveryService recovery, AuthService auth) {
        this.recovery = recovery;
        this.auth = auth;
    }

    @GetMapping("/recovery-email")
    public Result<RecoveryEmail> boundEmail(@RequestAttribute("currentUser") AppUser user) {
        return Result.ok(new RecoveryEmail(user.getRecoveryEmail()));
    }

    @PostMapping("/recovery-email/request")
    public Result<Void> requestBinding(@Valid @RequestBody BindingRequest input,
                                       @RequestAttribute("currentUser") AppUser user, HttpServletRequest request) {
        recovery.requestBinding(user, input.email(), input.password(), request.getRemoteAddr());
        return Result.ok();
    }

    @PublicApi
    @PostMapping("/recovery-email/confirm")
    public Result<Void> confirmBinding(@Valid @RequestBody TokenRequest input, HttpServletRequest request) {
        recovery.confirmBinding(input.token(), request.getRemoteAddr());
        return Result.ok();
    }

    @PublicApi
    @PostMapping("/password-reset/request")
    public Result<Void> requestReset(@Valid @RequestBody EmailRequest input, HttpServletRequest request) {
        recovery.requestReset(input.email(), request.getRemoteAddr());
        return Result.ok();
    }

    @PublicApi
    @PostMapping("/password-reset/confirm")
    public Result<Void> confirmReset(@Valid @RequestBody ResetRequest input,
                                    HttpServletRequest request, HttpServletResponse response) {
        recovery.confirmReset(input.token(), input.password(), request.getRemoteAddr());
        auth.logout(response);
        return Result.ok();
    }

    record RecoveryEmail(String email) {}
    record EmailRequest(@NotBlank @Email @Size(max = 254) String email) {}
    record BindingRequest(@NotBlank @Email @Size(max = 254) String email,
                          @NotBlank @Size(max = 40) String password) {}
    record TokenRequest(@NotBlank @Pattern(regexp = TOKEN_FORMAT) String token) {}
    record ResetRequest(@NotBlank @Pattern(regexp = TOKEN_FORMAT) String token,
                        @NotBlank @Size(min = 8, max = 40) String password) {}
}

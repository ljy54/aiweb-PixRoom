package com.pixroom.user;

import com.pixroom.auth.dto.UpdateMeRequest;
import com.pixroom.common.api.Result;
import com.pixroom.user.vo.UserVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/me")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @PatchMapping
    public Result<UserVO> updateMe(@RequestAttribute("userId") Long userId,
                                   @Valid @RequestBody UpdateMeRequest request) {
        return Result.ok(userService.updateMe(userId, request));
    }
}

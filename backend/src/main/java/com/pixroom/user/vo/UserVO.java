package com.pixroom.user.vo;

import com.pixroom.user.entity.AppUser;

public record UserVO(
        Long id,
        String username,
        String nickname,
        String avatarUrl,
        String role,
        String bio
) {
    public static UserVO from(AppUser user) {
        return new UserVO(
                user.getId(),
                user.getUsername(),
                user.getNickname(),
                user.getAvatarMediaId() == null ? null : "/media/" + user.getAvatarMediaId(),
                user.getRole(),
                user.getBio()
        );
    }
}

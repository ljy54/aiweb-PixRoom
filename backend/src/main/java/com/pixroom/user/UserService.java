package com.pixroom.user;

import com.pixroom.auth.dto.UpdateMeRequest;
import com.pixroom.common.exception.ApiException;
import com.pixroom.user.entity.AppUser;
import com.pixroom.user.mapper.UserMapper;
import com.pixroom.user.vo.UserVO;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
public class UserService {

    private final UserMapper userMapper;

    public UserService(UserMapper userMapper) {
        this.userMapper = userMapper;
    }

    @Transactional
    public UserVO updateMe(long userId, UpdateMeRequest request) {
        AppUser user = userMapper.selectById(userId);
        if (user == null) {
            throw ApiException.notFound("用户不存在");
        }
        if (request.nickname() != null && !request.nickname().isBlank()) {
            user.setNickname(request.nickname().trim());
        }
        if (request.bio() != null) {
            user.setBio(request.bio().trim());
        }
        user.setUpdatedAt(LocalDateTime.now());
        userMapper.updateById(user);
        return UserVO.from(user);
    }
}

package com.pixroom.auth;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pixroom.auth.dto.LoginRequest;
import com.pixroom.auth.dto.RegisterRequest;
import com.pixroom.common.auth.JwtService;
import com.pixroom.common.config.AppProperties;
import com.pixroom.common.exception.ApiException;
import com.pixroom.common.util.RateLimiter;
import com.pixroom.pet.entity.Pet;
import com.pixroom.pet.mapper.PetMapper;
import com.pixroom.room.entity.Room;
import com.pixroom.room.mapper.RoomMapper;
import com.pixroom.user.entity.AppUser;
import com.pixroom.user.mapper.UserMapper;
import com.pixroom.user.vo.UserVO;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Map;

@Service
public class AuthService {

    private static final Map<String, String> DEFAULT_PET_PALETTE = Map.of(
            "body", "#8fd3c7",
            "belly", "#f4f1e8",
            "accent", "#7aa7ff",
            "eye", "#171a21"
    );

    private final UserMapper userMapper;
    private final PetMapper petMapper;
    private final RoomMapper roomMapper;
    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AppProperties appProperties;
    private final RateLimiter rateLimiter;
    private final ObjectMapper objectMapper;
    @org.springframework.beans.factory.annotation.Autowired(required=false) private org.springframework.core.env.Environment environment;

    public AuthService(UserMapper userMapper, PetMapper petMapper, RoomMapper roomMapper, JdbcTemplate jdbc,
                       PasswordEncoder passwordEncoder, JwtService jwtService,
                       AppProperties appProperties, RateLimiter rateLimiter, ObjectMapper objectMapper) {
        this.userMapper = userMapper;
        this.petMapper = petMapper;
        this.roomMapper = roomMapper;
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.appProperties = appProperties;
        this.rateLimiter = rateLimiter;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public UserVO register(RegisterRequest request, String ip, HttpServletResponse response) {
        rateLimiter.check("register:" + ip, environment != null && environment.acceptsProfiles(org.springframework.core.env.Profiles.of("e2e")) ? environment.getProperty("app.e2e.registration-limit", Integer.class, 3) : 3, Duration.ofHours(1));
        String username = request.username().trim();
        Long exists = userMapper.selectCount(Wrappers.<AppUser>lambdaQuery().eq(AppUser::getUsername, username));
        if (exists != null && exists > 0) {
            throw ApiException.badRequest("用户名已被占用");
        }
        LocalDateTime now = LocalDateTime.now();
        AppUser user = new AppUser();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setNickname(request.nickname().trim());
        user.setRole("USER");
        user.setStatus("ACTIVE");
        user.setCreatedAt(now);
        user.setUpdatedAt(now);
        userMapper.insert(user);

        createDefaultPet(user.getId(), now);
        createDefaultRoom(user.getId(), now);
        writeCookie(response, jwtService.generate(user.getId(), user.getRole(), user.getAuthVersion()));
        return UserVO.from(user);
    }

    public UserVO login(LoginRequest request, String ip, HttpServletResponse response) {
        String username = request.username().trim();
        rateLimiter.check("login:" + ip + ":" + username.toLowerCase(Locale.ROOT), 6, Duration.ofMinutes(1));
        AppUser user = userMapper.selectOne(Wrappers.<AppUser>lambdaQuery().eq(AppUser::getUsername, username));
        if (user == null || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new ApiException(40101, 401, "用户名或密码错误");
        }
        if (!user.isActive()) {
            throw new ApiException(40301, 403, "账号已被封禁");
        }
        writeCookie(response, jwtService.generate(user.getId(), user.getRole(), user.getAuthVersion()));
        return UserVO.from(user);
    }

    public void logout(HttpServletResponse response) {
        ResponseCookie cookie = ResponseCookie.from(AuthInterceptorConstants.COOKIE_NAME, "")
                .httpOnly(true)
                .path("/")
                .sameSite("Lax")
                .maxAge(0)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private void writeCookie(HttpServletResponse response, String token) {
        boolean secure = appProperties.origin() != null && appProperties.origin().startsWith("https");
        ResponseCookie cookie = ResponseCookie.from(AuthInterceptorConstants.COOKIE_NAME, token)
                .httpOnly(true)
                .path("/")
                .sameSite("Lax")
                .secure(secure)
                .maxAge(Duration.ofDays(appProperties.jwtDays()))
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private void createDefaultPet(Long userId, LocalDateTime now) {
        Pet pet = new Pet();
        pet.setUserId(userId);
        pet.setName("小鲸");
        pet.setSpecies("WHALE");
        try {
            pet.setPaletteJson(objectMapper.writeValueAsString(DEFAULT_PET_PALETTE));
        } catch (Exception e) {
            pet.setPaletteJson("{\"body\":\"#8fd3c7\",\"belly\":\"#f4f1e8\",\"accent\":\"#7aa7ff\",\"eye\":\"#171a21\"}");
        }
        pet.setLevel(1);
        pet.setExp(0);
        pet.setMood(72);
        pet.setEnergy(82);
        pet.setHunger(18);
        pet.setLastTickAt(now);
        pet.setCreatedAt(now);
        pet.setUpdatedAt(now);
        petMapper.insert(pet);
    }

    private void createDefaultRoom(Long userId, LocalDateTime now) {
        Room room = new Room();
        room.setUserId(userId);
        room.setName("我的像素小屋");
        room.setWidth(24);
        room.setHeight(16);
        room.setWallStyle("night");
        room.setFloorStyle("wood");
        room.setVersion(1);
        room.setVisibility("PRIVATE");
        room.setCreatedAt(now);
        room.setUpdatedAt(now);
        roomMapper.insert(room);
        jdbc.update("""
                INSERT INTO room_placement (room_id, component_id, x, y, layer, rotation, z_index)
                SELECT ?, p.component_id, p.x, p.y, p.layer, 0, p.z_index
                FROM starter_room_placement p JOIN pixel_component c ON c.id = p.component_id
                WHERE c.status = 'ACTIVE' AND c.visibility = 'PUBLIC'
                ORDER BY p.id
                """, room.getId());
        jdbc.update("""
                INSERT INTO user_component (user_id, component_id, source)
                SELECT DISTINCT ?, component_id, 'IMPORTED' FROM room_placement WHERE room_id = ?
                """, userId, room.getId());
    }

    /** 常量隔离，避免 Service 依赖拦截器实现类。 */
    public interface AuthInterceptorConstants {
        String COOKIE_NAME = "pixroom_token";
    }
}

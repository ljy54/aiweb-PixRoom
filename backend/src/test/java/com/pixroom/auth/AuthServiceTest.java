package com.pixroom.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pixroom.auth.dto.RegisterRequest;
import com.pixroom.common.auth.JwtService;
import com.pixroom.common.config.AppProperties;
import com.pixroom.common.util.RateLimiter;
import com.pixroom.pet.entity.Pet;
import com.pixroom.pet.mapper.PetMapper;
import com.pixroom.room.entity.Room;
import com.pixroom.room.mapper.RoomMapper;
import com.pixroom.user.entity.AppUser;
import com.pixroom.user.mapper.UserMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuthServiceTest {

    private final UserMapper userMapper = mock(UserMapper.class);
    private final PetMapper petMapper = mock(PetMapper.class);
    private final RoomMapper roomMapper = mock(RoomMapper.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final JwtService jwtService = mock(JwtService.class);
    private final HttpServletResponse response = mock(HttpServletResponse.class);
    private final AppProperties properties = new AppProperties(
            "http://127.0.0.1:5173", "test-secret", "data-secret", 7, "./data/uploads", 1024);
    private final RateLimiter rateLimiter = new RateLimiter();
    private final ObjectMapper objectMapper = new ObjectMapper();

    private AuthService service() {
        return new AuthService(userMapper, petMapper, roomMapper, jdbc, passwordEncoder,
                jwtService, properties, rateLimiter, objectMapper);
    }

    @Test
    void registerCreatesFurnished24x16HomeRoom() {
        when(userMapper.selectCount(any())).thenReturn(0L);
        when(userMapper.insert(any(AppUser.class))).thenAnswer(invocation -> {
            AppUser user = invocation.getArgument(0);
            user.setId(99L);
            return 1;
        });
        when(passwordEncoder.encode(anyString())).thenReturn("hashed");
        when(roomMapper.insert(any(Room.class))).thenAnswer(invocation -> {
            Room room = invocation.getArgument(0);
            room.setId(77L);
            return 1;
        });
        when(jwtService.generate(anyLong(), anyString(), anyInt())).thenReturn("token");

        service().register(new RegisterRequest("new_user", "新鲸", "password123"), "127.0.0.1", response);

        ArgumentCaptor<Room> room = ArgumentCaptor.forClass(Room.class);
        verify(roomMapper).insert(room.capture());
        assertThat(room.getValue().getUserId()).isEqualTo(99L);
        assertThat(room.getValue().getWidth()).isEqualTo(24);
        assertThat(room.getValue().getHeight()).isEqualTo(16);
        verify(jdbc).update(contains("FROM starter_room_placement"), eq(77L));
        verify(jdbc).update(contains("INSERT INTO user_component"), eq(99L), eq(77L));

        ArgumentCaptor<Pet> pet = ArgumentCaptor.forClass(Pet.class);
        verify(petMapper).insert(pet.capture());
        assertThat(pet.getValue().getUserId()).isEqualTo(99L);
    }
}

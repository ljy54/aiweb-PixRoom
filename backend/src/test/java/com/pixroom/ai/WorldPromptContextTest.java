package com.pixroom.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.junit.jupiter.api.Assertions.*;

class WorldPromptContextTest {
    @Test
    void contextUsesOwnersRealLocationAndOnlyCompletedActiveBuildings() {
        JdbcTemplate jdbc = new JdbcTemplate(new DriverManagerDataSource(
                "jdbc:h2:mem:prompt-" + System.nanoTime() + ";MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", ""));
        jdbc.execute("CREATE TABLE private_world(user_id BIGINT PRIMARY KEY,state_json CLOB)");
        jdbc.update("INSERT INTO private_world VALUES(?,?)", 9L, """
                {"actor":{"scene":"BEACH","state":"ACTING","activityLabel":"看海浪"},
                 "placements":[
                   {"kind":"BUILDING","active":true,"name":"阅读亭"},
                   {"kind":"BUILDING","active":false,"name":"已拆除的亭子"}],
                 "proposals":[{"name":"尚未同意的观星平台","status":"PENDING"}]}
                """);
        WorldPromptContext context = new WorldPromptContext(jdbc, new ObjectMapper());
        WorldPromptContext.Info info = context.read(9);
        assertTrue(info.prompt().contains("海边"));
        assertTrue(info.prompt().contains("看海浪"));
        assertTrue(info.prompt().contains("阅读亭"));
        assertFalse(info.prompt().contains("已拆除的亭子"));
        assertFalse(info.prompt().contains("尚未同意的观星平台"));
        assertEquals("", context.read(10).prompt());
        assertTrue(info.line().contains("海边"));
    }
}

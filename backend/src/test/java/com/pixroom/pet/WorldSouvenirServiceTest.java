package com.pixroom.pet;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import static org.junit.jupiter.api.Assertions.*;

class WorldSouvenirServiceTest {
    @Test
    void shellBecomesOnePrivateReusableComponentForItsOwner() {
        JdbcTemplate jdbc = new JdbcTemplate(new DriverManagerDataSource(
                "jdbc:h2:mem:shell-" + System.nanoTime() + ";MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", ""));
        jdbc.execute("CREATE TABLE world_souvenir(user_id BIGINT,template VARCHAR(32),component_id BIGINT,PRIMARY KEY(user_id,template))");
        jdbc.execute("CREATE TABLE pixel_component(id BIGINT AUTO_INCREMENT PRIMARY KEY,author_id BIGINT,name VARCHAR(20),"
                + "category VARCHAR(16),width INT,height INT,palette_json CLOB,pixels_json CLOB,anchor_x INT,anchor_y INT,"
                + "footprint_w INT,footprint_h INT,layer INT,tags_json CLOB,visibility VARCHAR(16),status VARCHAR(16),"
                + "usage_count INT,created_at TIMESTAMP,updated_at TIMESTAMP)");
        jdbc.execute("CREATE TABLE user_component(id BIGINT AUTO_INCREMENT PRIMARY KEY,user_id BIGINT,component_id BIGINT,"
                + "source VARCHAR(16),created_at TIMESTAMP,UNIQUE(user_id,component_id))");
        WorldSouvenirService service = new WorldSouvenirService(jdbc);
        long first = service.ensureShell(9);
        assertEquals(first, service.ensureShell(9));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM pixel_component", Integer.class));
        assertEquals("PRIVATE", jdbc.queryForObject("SELECT visibility FROM pixel_component WHERE id=?", String.class, first));
        assertEquals(9L, jdbc.queryForObject("SELECT user_id FROM user_component WHERE component_id=?", Long.class, first));
        assertNotEquals(first, service.ensureShell(10));
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM world_souvenir", Integer.class));
        String pixels = jdbc.queryForObject("SELECT pixels_json FROM pixel_component WHERE id=?", String.class, first);
        assertEquals(256, pixels.substring(1, pixels.length() - 1).split(",").length);
    }
}

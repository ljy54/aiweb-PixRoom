package com.pixroom.pet;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Real SQL fixtures: world history must not be merged away or resurrect deleted memories. */
class PetWorldMemoryServiceTest {
    private JdbcTemplate jdbc;
    private PetWorldMemoryService service;
    private MemoryPolicy policy;
    private MemorySources sources;

    @BeforeEach
    void setUp() {
        DriverManagerDataSource source = new DriverManagerDataSource(
                "jdbc:h2:mem:world-memory-" + System.nanoTime() + ";MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", "");
        jdbc = new JdbcTemplate(source);
        jdbc.execute("CREATE TABLE pet_life_event (id BIGINT PRIMARY KEY,user_id BIGINT,pet_id BIGINT,"
                + "title VARCHAR(80),detail VARCHAR(300),dedupe_key VARCHAR(64),"
                + "memory_state VARCHAR(16),memory_id BIGINT,occurred_at TIMESTAMP)");
        jdbc.execute("CREATE TABLE pet_memory (id BIGINT AUTO_INCREMENT PRIMARY KEY,user_id BIGINT,pet_id BIGINT,"
                + "type VARCHAR(16),content VARCHAR(500),source VARCHAR(16),visibility VARCHAR(16),importance INT,"
                + "use_count INT,dedupe_key VARCHAR(64),source_ref VARCHAR(64),valid_to TIMESTAMP,"
                + "created_at TIMESTAMP,updated_at TIMESTAMP,expires_at TIMESTAMP,archived_at TIMESTAMP,"
                + "pinned_at TIMESTAMP,tier VARCHAR(12) DEFAULT 'RECENT',row_version BIGINT DEFAULT 0,"
                + "UNIQUE(user_id,dedupe_key))");
        jdbc.execute("CREATE TABLE pet_memory_origin (user_id BIGINT,origin_kind VARCHAR(12),origin_id BIGINT,"
                + "claim_key VARCHAR(64),memory_id BIGINT,revoked BOOLEAN DEFAULT FALSE,"
                + "PRIMARY KEY (user_id,origin_kind,origin_id,claim_key))");
        policy = MemoryTestSupport.policy(Clock.systemUTC());
        sources = new MemorySources(jdbc, policy);
        service = new PetWorldMemoryService(jdbc, policy, sources);
    }

    @Test
    void replayKeepsOneMemoryAndPreservesWorldSource() {
        event(1, 9, "BUILD:object-a", "搭好了阅读亭");
        Long first = service.syncEvent(9, 1);
        assertNotNull(first);
        assertEquals(first, service.syncEvent(9, 1));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM pet_memory", Integer.class));
        assertEquals("WORLD", jdbc.queryForObject("SELECT source FROM pet_memory", String.class));
        assertEquals("WORLD:1", jdbc.queryForObject("SELECT source_ref FROM pet_memory", String.class));
        assertEquals("WRITTEN", jdbc.queryForObject("SELECT memory_state FROM pet_life_event", String.class));
    }

    @Test
    void similarIndependentEventsRemainTraceable() {
        event(1, 9, "READ:1", "在阅读亭看了一会儿书");
        event(2, 9, "READ:2", "在阅读亭看了一会儿书");
        assertNotEquals(service.syncEvent(9, 1), service.syncEvent(9, 2));
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM pet_memory", Integer.class));
    }

    @Test
    void deletionTombstoneSurvivesMissingMemoryRowAndReplay() {
        event(1, 9, "DECOR:object-a", "摆下了一枚贝壳");
        long id = service.syncEvent(9, 1);
        service.markDeleted(9, id);
        jdbc.update("DELETE FROM pet_memory WHERE id=?", id);
        assertNull(service.syncEvent(9, 1));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM pet_memory", Integer.class));
        assertEquals("DELETED", jdbc.queryForObject("SELECT memory_state FROM pet_life_event", String.class));
    }

    @Test
    void anotherOwnerCannotReadSynchronizeOrInvalidateAnEvent() {
        event(1, 9, "BUILD:object-a", "搭好了阅读亭");
        assertNull(service.syncEvent(10, 1));
        long id = service.syncEvent(9, 1);
        service.invalidateObjectMemory(10, "object-a");
        assertNull(jdbc.queryForObject("SELECT valid_to FROM pet_memory WHERE id=?", Object.class, id));
        service.invalidateObjectMemory(9, "object-a");
        assertNotNull(jdbc.queryForObject("SELECT valid_to FROM pet_memory WHERE id=?", Object.class, id));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM pet_life_event", Integer.class));
    }

    private void event(long id, long userId, String key, String title) {
        jdbc.update("INSERT INTO pet_life_event VALUES(?,?,?,?,?,?,?,NULL,?)",
                id, userId, 1L, title, "真实世界活动", key, "PENDING", policy.now());
    }

    @Test
    void modelEventFilterBlocksPrivateExpiredAndDeletedWhileTimelineStillExists() {
        event(1, 9, "READ:1", "星星观测");
        long id = service.syncEvent(9, 1);
        assertEquals(Set.of(1L), sources.allowedEvents(9, Set.of(1L)));
        jdbc.update("UPDATE pet_memory SET expires_at=? WHERE id=?", policy.now().minusSeconds(1), id);
        assertTrue(sources.allowedEvents(9, Set.of(1L)).isEmpty());
        jdbc.update("UPDATE pet_memory SET pinned_at=?,visibility='PRIVATE' WHERE id=?", LocalDateTime.now(), id);
        assertTrue(sources.allowedEvents(9, Set.of(1L)).isEmpty());
        jdbc.update("DELETE FROM pet_memory WHERE id=?", id);
        assertTrue(sources.allowedEvents(9, Set.of(1L)).isEmpty());
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM pet_life_event", Integer.class));
    }
}

package com.pixroom.pet;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;

/** Event identities are kept separate from the fuzzy consolidation of conversational facts. */
@Service
public class PetWorldMemoryService {
    private final JdbcTemplate jdbc;
    private final MemoryPolicy policy;
    private final MemorySources sources;

    public PetWorldMemoryService(JdbcTemplate jdbc, MemoryPolicy policy, MemorySources sources) {
        this.jdbc = jdbc;
        this.policy = policy;
        this.sources = sources;
    }

    @Transactional
    public Long syncEvent(long userId, long eventId) {
        List<Event> rows = jdbc.query("SELECT id,pet_id,title,detail,memory_state,memory_id,occurred_at "
                        + "FROM pet_life_event WHERE user_id=? AND id=? FOR UPDATE",
                (rs, index) -> new Event(rs.getLong("id"), rs.getLong("pet_id"), rs.getString("title"),
                        rs.getString("detail"), rs.getString("memory_state"), rs.getObject("memory_id", Long.class),
                        rs.getObject("occurred_at", LocalDateTime.class)),
                userId, eventId);
        if (rows.isEmpty()) return null;
        Event event = rows.get(0);
        if ("WRITTEN".equals(event.state())) return event.memoryId();
        if (!"PENDING".equals(event.state())) return null;

        String key = digest(userId + "|WORLD:" + eventId);
        List<Long> existing = jdbc.query("SELECT id FROM pet_memory WHERE user_id=? AND dedupe_key=?",
                (rs, index) -> rs.getLong(1), userId, key);
        Long id;
        if (!existing.isEmpty()) {
            id = existing.get(0);
        } else {
            String content = event.title() + (event.detail() == null ? "" : "。" + event.detail());
            if (content.length() > 500) content = content.substring(0, 500);
            String savedContent = content;
            LocalDateTime now = policy.now();
            GeneratedKeyHolder keys = new GeneratedKeyHolder();
            jdbc.update(connection -> {
                var statement = connection.prepareStatement("INSERT INTO pet_memory "
                        + "(user_id,pet_id,type,content,source,visibility,importance,use_count,dedupe_key,source_ref,created_at,updated_at,expires_at) "
                        + "VALUES(?,?,'EVENT',?,'WORLD','AI',2,0,?,?,?,?,?)", Statement.RETURN_GENERATED_KEYS);
                statement.setLong(1, userId);
                statement.setLong(2, event.petId());
                statement.setString(3, savedContent);
                statement.setString(4, key);
                statement.setString(5, "WORLD:" + eventId);
                statement.setObject(6, now);
                statement.setObject(7, now);
                statement.setObject(8, event.occurredAt().plusDays(policy.recentDays()));
                return statement;
            }, keys);
            id = keys.getKey().longValue();
        }
        sources.link(userId, "EVENT", eventId, "WORLD", id);
        jdbc.update("UPDATE pet_life_event SET memory_state='WRITTEN',memory_id=? WHERE user_id=? AND id=?",
                id, userId, eventId);
        return id;
    }

    @Transactional
    public void markDeleted(long userId, long memoryId) {
        jdbc.update("UPDATE pet_life_event SET memory_state='DELETED',memory_id=NULL "
                + "WHERE user_id=? AND memory_id=?", userId, memoryId);
    }

    @Transactional
    public void invalidateObjectMemory(long userId, String marker) {
        if (marker == null || marker.isBlank()) return;
        LocalDateTime now = policy.now();
        jdbc.update("UPDATE pet_memory SET valid_to=?,updated_at=?,row_version=row_version+1 WHERE user_id=? AND source='WORLD' "
                        + "AND id IN (SELECT memory_id FROM pet_life_event WHERE user_id=? AND LOCATE(?,dedupe_key)>0)",
                now, now, userId, userId, marker);
    }

    private static String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private record Event(long id, long petId, String title, String detail, String state, Long memoryId,
                         LocalDateTime occurredAt) { }
}

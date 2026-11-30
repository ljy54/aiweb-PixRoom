package com.pixroom.pet;

import com.pixroom.pet.vo.PetLifeEventVO;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
public class MemorySources {
    public record Ref(String type, long id, long version) {
        public Ref(String type, long id) { this(type, id, 0); }
    }

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate named;
    private final MemoryPolicy policy;

    public MemorySources(JdbcTemplate jdbc, MemoryPolicy policy) {
        this.jdbc = jdbc;
        this.named = new NamedParameterJdbcTemplate(jdbc);
        this.policy = policy;
    }

    public record Origin(Long memoryId, boolean revoked) {}

    public Origin origin(long userId, String kind, long id, String claim) {
        return jdbc.query("""
                SELECT memory_id,revoked FROM pet_memory_origin
                WHERE user_id=? AND origin_kind=? AND origin_id=? AND claim_key=?
                """, (rs, i) -> new Origin(rs.getObject(1, Long.class), rs.getBoolean(2)),
                userId, kind, id, claim).stream().findFirst().orElse(null);
    }

    public void link(long userId, String kind, long id, String claim, long memoryId) {
        jdbc.update("""
                INSERT INTO pet_memory_origin(user_id,origin_kind,origin_id,claim_key,memory_id) VALUES(?,?,?,?,?)
                ON DUPLICATE KEY UPDATE memory_id=pet_memory_origin.memory_id
                """, userId, kind, id, claim, memoryId);
    }

    public void linkActionMilestone(long userId, long eventId, String action, long memoryId) {
        jdbc.update("""
                INSERT INTO pet_memory_origin(user_id,origin_kind,origin_id,claim_key,memory_id)
                SELECT milestone.user_id,'EVENT',milestone.id,'ACTION_FIRST',?
                FROM pet_life_event milestone JOIN pet_life_event daily
                    ON daily.user_id=milestone.user_id AND DATE(daily.occurred_at)=DATE(milestone.occurred_at)
                WHERE daily.user_id=? AND daily.id=? AND milestone.dedupe_key=?
                ON DUPLICATE KEY UPDATE memory_id=pet_memory_origin.memory_id
                """, memoryId, userId, eventId, "FIRST:" + action);
    }

    public List<Long> eventIds(long userId, long memoryId) {
        return originIds(userId, memoryId, "EVENT");
    }

    public List<Long> originIds(long userId, long memoryId, String kind) {
        return jdbc.queryForList("""
                SELECT DISTINCT origin_id FROM pet_memory_origin
                WHERE user_id=? AND origin_kind=? AND memory_id=?
                """, Long.class, userId, kind, memoryId);
    }

    public void revokeOrigins(long userId, long memoryId) {
        jdbc.update("UPDATE pet_memory_origin SET revoked=TRUE WHERE user_id=? AND memory_id=?", userId, memoryId);
    }

    public void clearActivityReference(long userId, long memoryId) {
        jdbc.update("""
                UPDATE activity_event e JOIN activity_reflection r ON r.activity_id=e.activity_id
                JOIN shared_activity a ON a.id=r.activity_id
                SET e.payload_json=JSON_REMOVE(e.payload_json,'$.memoryTitle','$.memoryText','$.memoryId')
                WHERE a.user_id=? AND r.memory_id=? AND e.type='REACTION' AND e.cue IN ('END','STAR')
                """, userId, memoryId);
        jdbc.update("""
                UPDATE activity_reflection r JOIN shared_activity a ON a.id=r.activity_id
                SET r.memory_id=NULL WHERE a.user_id=? AND r.memory_id=?
                """, userId, memoryId);
    }

    public List<PetLifeEventVO> filterEvents(long userId, List<PetLifeEventVO> events) {
        var allowed = allowedEvents(userId, events.stream().map(PetLifeEventVO::id).toList());
        return events.stream().filter(event -> allowed.contains(event.id())).toList();
    }

    public Set<Long> allowedEvents(long userId, Collection<Long> ids) {
        if (ids.isEmpty()) return Set.of();
        var now = policy.now();
        String sql = """
                SELECT e.id FROM pet_life_event e
                WHERE e.user_id=:user AND e.id IN (:ids) AND e.memory_state NOT IN ('DELETED', 'PENDING')
                AND NOT EXISTS (
                    SELECT 1 FROM pet_memory_origin o
                    LEFT JOIN pet_memory m ON m.id=o.memory_id AND m.user_id=o.user_id
                    WHERE o.user_id=e.user_id AND o.origin_kind='EVENT' AND o.origin_id=e.id
                    AND (o.revoked OR m.id IS NULL OR NOT (%s))
                )
                """.formatted(readableNamed());
        return new HashSet<>(named.queryForList(sql, Map.of("user", userId, "ids", ids, "now", now), Long.class));
    }

    public boolean allowed(long userId, Collection<Ref> refs) {
        if (refs.isEmpty()) return true;
        Set<Long> events = new HashSet<>();
        Set<Long> chats = new HashSet<>();
        Set<Long> memories = new HashSet<>();
        for (Ref ref : refs) {
            switch (ref.type()) {
                case "EVENT" -> events.add(ref.id());
                case "CHAT" -> chats.add(ref.id());
                case "MEMORY" -> memories.add(ref.id());
                default -> { return false; }
            }
        }
        var versions = readableVersions(userId, memories);
        return refs.stream().filter(ref -> "MEMORY".equals(ref.type()))
                .allMatch(ref -> Long.valueOf(ref.version()).equals(versions.get(ref.id())))
                && allowedEvents(userId, events).containsAll(events) && allowedChats(userId, chats).containsAll(chats);
    }

    private Map<Long, Long> readableVersions(long userId, Set<Long> ids) {
        if (ids.isEmpty()) return Map.of();
        String sql = "SELECT m.id,m.row_version FROM pet_memory m WHERE m.user_id=:user AND m.id IN (:ids) AND "
                + readableNamed();
        return named.query(sql, Map.of("user", userId, "ids", ids, "now", policy.now()), rs -> {
            Map<Long, Long> versions = new HashMap<>();
            while (rs.next()) versions.put(rs.getLong(1), rs.getLong(2));
            return versions;
        });
    }

    private List<Long> allowedChats(long userId, Collection<Long> ids) {
        if (ids.isEmpty()) return List.of();
        return named.queryForList("""
                SELECT msg.id FROM ai_message msg JOIN ai_conversation c ON c.id=msg.conversation_id
                WHERE c.user_id=:user AND msg.role='user' AND msg.id IN (:ids)
                AND NOT EXISTS (
                    SELECT 1 FROM pet_memory_origin o
                    LEFT JOIN pet_memory m ON m.id=o.memory_id AND m.user_id=o.user_id
                    WHERE o.user_id=c.user_id AND o.origin_kind='CHAT' AND o.origin_id=msg.id
                    AND (o.revoked OR m.id IS NULL OR NOT (%s))
                )
                """.formatted(readableNamed()), Map.of("user", userId, "ids", ids, "now", policy.now()), Long.class);
    }

    private static String readableNamed() {
        return MemoryPolicy.readableSql("m").replace("?", ":now");
    }

    public List<Ref> replySources(long messageId) {
        return jdbc.query("""
                SELECT source_type,source_id,source_version FROM ai_message_source WHERE message_id=?
                """, (rs, i) -> new Ref(rs.getString(1), rs.getLong(2), rs.getLong(3)), messageId);
    }

    public void saveReplySources(long messageId, Collection<Ref> refs) {
        jdbc.batchUpdate("""
                INSERT INTO ai_message_source(message_id,source_type,source_id,source_version) VALUES(?,?,?,?)
                """, refs.stream().map(ref -> new Object[]{messageId, ref.type(), ref.id(), ref.version()}).toList());
    }

    public List<Ref> ownerSources(long userId, String ownerType, long ownerId) {
        return jdbc.query("""
                SELECT DISTINCT e.source_type,e.source_id,COALESCE(m.row_version,0)
                FROM pet_life_evidence e LEFT JOIN pet_memory m
                    ON e.source_type='MEMORY' AND m.user_id=e.user_id AND m.id=e.source_id
                WHERE e.user_id=? AND e.owner_type=? AND e.owner_id=?
                """, (rs, i) -> new Ref(rs.getString(1), rs.getLong(2), rs.getLong(3)), userId, ownerType, ownerId);
    }
}

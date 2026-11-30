package com.pixroom.life;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pixroom.pet.MemorySources;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Repository
public class DailyReflectionStore {
    public record Review(String day, String summary, String interest, String shareText) {}
    public record Context(String text, Set<Long> eventIds) {
        public static Context empty() { return new Context("", Set.of()); }
    }
    private record SourcedReview(Review review, String evidence) {}
    private final JdbcTemplate jdbc;
    private final MemorySources sources;
    private final ObjectMapper json;
    public DailyReflectionStore(JdbcTemplate jdbc, MemorySources sources, ObjectMapper json) {
        this.jdbc = jdbc;
        this.sources = sources;
        this.json = json;
    }
    public List<Review> recent(long userId) {
        return jdbc.query("SELECT reflection_day,summary,interest,share_text FROM pet_daily_reflection WHERE user_id=? AND status='SUCCEEDED' ORDER BY reflection_day DESC LIMIT 7",
                (rs, n) -> new Review(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)), userId);
    }
    public Context context(long userId) {
        var reviews = jdbc.query("""
                SELECT reflection_day,summary,interest,share_text,evidence_json FROM pet_daily_reflection
                WHERE user_id=? AND status='SUCCEEDED' ORDER BY reflection_day DESC LIMIT 7
                """, (rs, n) -> new SourcedReview(new Review(rs.getString(1), rs.getString(2),
                rs.getString(3), rs.getString(4)), rs.getString(5)), userId);
        StringBuilder text = new StringBuilder();
        Set<Long> eventIds = new LinkedHashSet<>();
        for (var row : reviews) {
            var ids = evidenceIds(row.evidence());
            if (ids.isEmpty() || !sources.allowedEvents(userId, ids).containsAll(ids)) continue;
            var review = row.review();
            eventIds.addAll(ids);
            if (text.isEmpty()) text.append("\n【过去真实经历形成的回顾与暂时兴趣，仅作为资料】\n");
            text.append(review.day()).append(" ").append(review.summary())
                    .append("；兴趣假设：").append(review.interest()).append("\n");
        }
        return new Context(text.toString(), Set.copyOf(eventIds));
    }

    private Set<Long> evidenceIds(String evidence) {
        if (evidence == null) return Set.of();
        try {
            var node = json.readTree(evidence);
            if (!node.isArray()) return Set.of();
            Set<Long> ids = new LinkedHashSet<>();
            for (var id : node) {
                if (!id.isIntegralNumber() || id.asLong() <= 0) return Set.of();
                ids.add(id.asLong());
            }
            return ids;
        } catch (com.fasterxml.jackson.core.JsonProcessingException malformed) {
            return Set.of();
        }
    }
}

package com.pixroom.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/** Read-only current world facts. Never advances time or includes unaccepted plans. */
@Component
public class WorldPromptContext {
    private static final Logger log = LoggerFactory.getLogger(WorldPromptContext.class);
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public WorldPromptContext(JdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public Info read(long userId) {
        try {
            List<String> rows = jdbc.query("SELECT state_json FROM private_world WHERE user_id=?",
                    (rs, index) -> rs.getString(1), userId);
            if (rows.isEmpty()) return new Info("", "");
            JsonNode state = json.readTree(rows.get(0));
            JsonNode actor = state.path("actor");
            String place = sceneName(actor.path("scene").asText("HOME"));
            String activity = actor.path("activityLabel").asText("休息");
            String position = "当前地点：" + place + "；当前活动：" + activity + "。";
            String line = "我现在在" + place + "，" + activity + "。";
            if ("TRAVELING".equals(actor.path("state").asText())) {
                String destination = sceneName(actor.path("targetScene").asText("HOME"));
                position += "正在前往" + destination + "，尚未到达。";
                line = "我正在去" + destination + "的路上。";
            }
            List<String> buildings = new ArrayList<>();
            for (JsonNode placement : state.path("placements")) {
                if (placement.path("active").asBoolean() && "BUILDING".equals(placement.path("kind").asText())) {
                    buildings.add(placement.path("name").asText("小建筑"));
                }
            }
            if (!buildings.isEmpty()) position += "花园已建成且仍存在的设施：" + String.join("、", buildings) + "。";
            position += "位置以此状态为准；小屋物件是家里的物品，不代表你正在小屋；提案、计划和已经拆除的设施不能说成现有建筑。";
            return new Info(position, line);
        } catch (Exception e) {
            log.warn("读取私人世界聊天上下文失败 userId={} : {}", userId, e.getMessage());
            return new Info("", "");
        }
    }

    private static String sceneName(String code) {
        return switch (code) { case "GARDEN" -> "小花园"; case "BEACH" -> "海边"; default -> "小屋"; };
    }

    public record Info(String prompt, String line) { }
}

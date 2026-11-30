package com.pixroom.world;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import java.util.List;
@Repository
public class WorldRepository {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    public WorldRepository(JdbcTemplate jdbc,ObjectMapper json){this.jdbc=jdbc;this.json=json;}
    public WorldState find(long userId,boolean lock) {
        List<String> rows=jdbc.query("SELECT state_json FROM private_world WHERE user_id=?"+(lock?" FOR UPDATE":""),
                (rs,n)->rs.getString(1),userId);
        if(rows.isEmpty())return null;
        try{return json.readValue(rows.get(0),WorldState.class);}catch(JsonProcessingException e){throw new IllegalStateException("世界数据损坏",e);}
    }
    public void initialize(long userId,WorldState state) {
        jdbc.update("INSERT INTO private_world(user_id,version,state_json) VALUES(?,?,?) ON DUPLICATE KEY UPDATE user_id=user_id",
                userId,state.version,encode(state));
    }
    public void save(long userId,WorldState state){jdbc.update("UPDATE private_world SET version=?,state_json=? WHERE user_id=?",state.version,encode(state),userId);}
    private String encode(WorldState state){try{return json.writeValueAsString(state);}catch(JsonProcessingException e){throw new IllegalStateException(e);}}
}

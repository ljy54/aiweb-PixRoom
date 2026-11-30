package com.pixroom.pet;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Statement;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/** A souvenir is private, editable pixel inventory; discovering another shell does not duplicate it. */
@Service
public class WorldSouvenirService {
    private final JdbcTemplate jdbc;
    public WorldSouvenirService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Transactional
    public long ensureShell(long userId) {
        List<Long> found = jdbc.query("SELECT component_id FROM world_souvenir WHERE user_id=? AND template='shell'",
                (rs, index) -> rs.getLong(1), userId);
        if (!found.isEmpty()) return found.get(0);
        GeneratedKeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement("INSERT INTO pixel_component "
                    + "(author_id,name,category,width,height,palette_json,pixels_json,anchor_x,anchor_y,footprint_w,footprint_h,"
                    + "layer,tags_json,visibility,status,usage_count,created_at,updated_at) "
                    + "VALUES(?,'海边的贝壳','FLOOR',16,16,?,?,7,14,1,1,1,?,'PRIVATE','DRAFT',0,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)",
                    Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, userId);
            statement.setString(2, "[\"#00000000\",\"#9B566B\",\"#E4A0A5\",\"#FFD7B8\",\"#FFF1D5\"]");
            statement.setString(3, pixels());
            statement.setString(4, "[\"私人世界\",\"海边\",\"纪念品\"]");
            return statement;
        }, keys);
        long id = keys.getKey().longValue();
        jdbc.update("INSERT INTO user_component(user_id,component_id,source,created_at) VALUES(?,?,'CREATED',CURRENT_TIMESTAMP)", userId, id);
        jdbc.update("INSERT INTO world_souvenir(user_id,template,component_id) VALUES(?,'shell',?)", userId, id);
        return id;
    }

    private static String pixels() {
        String[] rows = {
                "0000000000000000", "0000000000000000", "0000001111000000", "0000113443110000",
                "0001343443431000", "0013434343433100", "0014343434343100", "0134343434343310",
                "0133434343433310", "0123343434333210", "0012334343322100", "0001223333221000",
                "0000012332100000", "0000011221100000", "0000000110000000", "0000000000000000"
        };
        return "[" + Arrays.stream(String.join("", rows).split(""))
                .collect(Collectors.joining(",")) + "]";
    }
}

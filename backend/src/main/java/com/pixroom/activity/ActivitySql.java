package com.pixroom.activity;

import com.pixroom.common.exception.ApiException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;

import java.sql.Statement;

final class ActivitySql {
    private ActivitySql() {}

    static long insert(JdbcTemplate jdbc, String sql, Object... args) {
        var key = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < args.length; i++) statement.setObject(i + 1, args[i]);
            return statement;
        }, key);
        var keys = key.getKeys();
        if (keys.size() <= 1) return key.getKey().longValue();
        // H2 会把 generated column 一起返回；MySQL 只返回自增主键。优先取 ID。
        for (var entry : keys.entrySet()) {
            if ("ID".equalsIgnoreCase(entry.getKey()) && entry.getValue() instanceof Number number) {
                return number.longValue();
            }
        }
        for (Object value : keys.values()) {
            if (value instanceof Number number) return number.longValue();
        }
        throw new IllegalStateException("没有生成主键");
    }

    static ApiException missing() {
        return new ApiException(40901, 409, "资源不存在或不属于你");
    }

    static void lockUser(JdbcTemplate jdbc, long userId) {
        jdbc.queryForObject("SELECT id FROM app_user WHERE id=? FOR UPDATE", Long.class, userId);
    }
}

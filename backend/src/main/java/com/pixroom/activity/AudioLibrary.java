package com.pixroom.activity;

import com.pixroom.common.exception.ApiException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

@Service
public class AudioLibrary {
    private static final long MAX_BYTES = 30L * 1024 * 1024;
    private static final String SELECT = "SELECT * FROM user_media WHERE user_id=? AND kind='AUDIO'";
    private static final RowMapper<Audio> AUDIO = (rs, i) -> new Audio(rs.getLong("id"),
            rs.getString("title"), rs.getString("mime"), rs.getLong("bytes"), rs.getLong("duration_ms"));

    public record Audio(long id, String title, String mime, long bytes, long durationMs) {}

    private final JdbcTemplate jdbc;
    private final PrivateMedia files;

    public AudioLibrary(JdbcTemplate jdbc, PrivateMedia files) {
        this.jdbc = jdbc;
        this.files = files;
    }

    public List<Audio> list(long userId) {
        return jdbc.query(SELECT + " AND deleted_at IS NULL ORDER BY id DESC", AUDIO, userId);
    }

    Audio require(long userId, long id, boolean includeDeleted) {
        return jdbc.query(SELECT + " AND id=?" + (includeDeleted ? "" : " AND deleted_at IS NULL"),
                AUDIO, userId, id).stream().findFirst().orElseThrow(ActivitySql::missing);
    }

    @Transactional
    public Audio upload(long userId, MultipartFile file, String title) {
        if (file.isEmpty()) throw AudioMetadata.invalid("请选择 30MB 以内的音频");
        if (file.getSize() > MAX_BYTES) throw ApiException.fileTooLarge("音频不能超过 30MB");
        String name = file.getOriginalFilename();
        int dot = name == null ? -1 : name.lastIndexOf('.');
        if (dot < 1) throw AudioMetadata.invalid("音频文件缺少扩展名");
        String extension = name.substring(dot + 1).toLowerCase(Locale.ROOT);
        String display = title == null || title.isBlank() ? name.substring(0, dot) : title;
        display = display.replaceAll("[\\p{Cntrl}]", "").strip();
        if (display.isEmpty()) throw AudioMetadata.invalid("请输入音频标题");
        display = display.substring(0, display.offsetByCodePoints(0, Math.min(80, display.codePointCount(0, display.length()))));

        ActivitySql.lockUser(jdbc, userId);
        if (list(userId).size() >= 20) throw AudioMetadata.invalid("最多保存 20 首音频，请先删除一首");
        try {
            byte[] bytes = file.getBytes();
            var info = AudioMetadata.read(extension, file.getContentType(), bytes);
            String stored = files.store("AUDIO", extension, bytes);
            long id = ActivitySql.insert(jdbc, """
                    INSERT INTO user_media(user_id,kind,title,mime,storage_path,bytes,duration_ms)
                    VALUES (?,'AUDIO',?,?,?,?,?)
                    """, userId, display, info.mime(), stored, bytes.length, info.durationMs());
            return new Audio(id, display, info.mime(), bytes.length, info.durationMs());
        } catch (IOException e) {
            throw new ApiException(50001, 500, "音频保存失败，请重试");
        }
    }

    PrivateMedia.Stream stream(long userId, long id) {
        return jdbc.query(SELECT + " AND id=? AND deleted_at IS NULL",
                (rs, i) -> files.open("AUDIO", rs.getString("storage_path"), rs.getString("mime")),
                userId, id).stream().findFirst().orElseThrow(ActivitySql::missing);
    }
}

package com.pixroom.activity;

import com.pixroom.ai.AiModelClient;
import com.pixroom.common.exception.ApiException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

@Service
public class PhotoLibrary {
    private static final long MAX_BYTES = 5L * 1024 * 1024;
    private static final String OWNED = " FROM user_media WHERE user_id=? AND kind='PHOTO' AND visibility='PRIVATE' AND deleted_at IS NULL";
    public record Interpretation(long id, String comment, Instant savedAt) {}
    public record History(List<Interpretation> entries, Long nextBeforeId) {}
    public record Photo(long id, String title, String mime, long bytes, Interpretation latestInterpretation) {}
    private static final int HISTORY_PAGE_SIZE = 20;

    private final JdbcTemplate jdbc;
    private final PrivateMedia files;

    public PhotoLibrary(JdbcTemplate jdbc, PrivateMedia files) {
        this.jdbc = jdbc;
        this.files = files;
    }

    List<Photo> list(long userId) {
        return jdbc.query("""
                SELECT m.id,m.title,m.mime,m.bytes,i.id AS interpretation_id,i.comment,i.saved_at
                FROM user_media m LEFT JOIN photo_interpretation i ON i.id=(
                    SELECT id FROM photo_interpretation WHERE photo_id=m.id ORDER BY id DESC LIMIT 1
                )
                WHERE m.user_id=? AND m.kind='PHOTO' AND m.visibility='PRIVATE' AND m.deleted_at IS NULL
                ORDER BY m.id DESC
                """, (rs, i) -> new Photo(rs.getLong("id"), rs.getString("title"), rs.getString("mime"),
                rs.getLong("bytes"), interpretation(rs)), userId);
    }

    History history(long userId, long photoId, Long beforeId) {
        requireOwned(userId, photoId);
        var rows = jdbc.query("""
                SELECT id AS interpretation_id,comment,saved_at FROM photo_interpretation
                WHERE photo_id=? AND id<? ORDER BY id DESC LIMIT ?
                """, (rs, i) -> interpretation(rs), photoId, beforeId == null ? Long.MAX_VALUE : beforeId, HISTORY_PAGE_SIZE + 1);
        if (rows.size() <= HISTORY_PAGE_SIZE) return new History(rows, null);
        var page = rows.subList(0, HISTORY_PAGE_SIZE);
        return new History(page, page.get(HISTORY_PAGE_SIZE - 1).id());
    }

    @Transactional
    public Interpretation saveInterpretation(long userId, long photoId, Long analysisId, String comment) {
        if (analysisId == null || comment == null || comment.isBlank()
                || comment.codePointCount(0, comment.length()) > 80) throw invalid("请选择要保存的 80 字以内的解读");
        ActivitySql.lockUser(jdbc, userId);
        requireOwned(userId, photoId);
        if (jdbc.queryForObject("""
                SELECT COUNT(*) FROM pet_ai_run WHERE id=? AND user_id=? AND purpose='SEE'
                AND trigger_key=? AND status='SUCCESS'
                """, Long.class, analysisId, userId, ActivityModels.photoTrigger(photoId)) == 0) {
            throw ActivitySql.missing();
        }
        jdbc.update("""
                INSERT INTO photo_interpretation(photo_id,ai_run_id,comment) VALUES (?,?,?)
                ON DUPLICATE KEY UPDATE id=id
                """, photoId, analysisId, comment.strip());
        return jdbc.queryForObject("""
                SELECT id AS interpretation_id,comment,saved_at FROM photo_interpretation WHERE photo_id=? AND ai_run_id=?
                """, (rs, i) -> interpretation(rs), photoId, analysisId);
    }

    @Transactional
    public void deleteInterpretation(long userId, long photoId, long interpretationId) {
        ActivitySql.lockUser(jdbc, userId);
        requireOwned(userId, photoId);
        jdbc.update("DELETE FROM photo_interpretation WHERE photo_id=? AND id=?", photoId, interpretationId);
    }

    private void requireOwned(long userId, long photoId) {
        if (jdbc.query("SELECT id" + OWNED + " AND id=?", (rs, i) -> rs.getLong("id"), userId, photoId).isEmpty()) {
            throw ActivitySql.missing();
        }
    }

    private static Interpretation interpretation(ResultSet rs) throws SQLException {
        long id = rs.getLong("interpretation_id");
        return rs.wasNull() ? null : new Interpretation(id, rs.getString("comment"), rs.getTimestamp("saved_at").toInstant());
    }

    @Transactional
    public Photo upload(long userId, MultipartFile file) {
        if (file.isEmpty()) throw invalid("请选择 5 MB 以内的照片");
        if (file.getSize() > MAX_BYTES) throw ApiException.fileTooLarge("照片不能超过 5 MB");
        String name = file.getOriginalFilename();
        int dot = name == null ? -1 : name.lastIndexOf('.');
        if (dot < 1) throw invalid("请选择 JPEG、PNG 或 WebP 照片");
        String extension = name.substring(dot + 1).toLowerCase(Locale.ROOT);
        String mime = switch (extension) {
            case "jpg", "jpeg" -> "image/jpeg";
            case "png" -> "image/png";
            case "webp" -> "image/webp";
            default -> throw invalid("请选择 JPEG、PNG 或 WebP 照片");
        };
        String declared = file.getContentType();
        if (declared != null && !"application/octet-stream".equals(declared) && !mime.equalsIgnoreCase(declared)) {
            throw invalid("照片格式与文件扩展名不匹配");
        }
        String title = ActivityModels.clip(name.substring(0, dot).replaceAll("[\\p{Cntrl}]", "").strip(), 80);
        if (title.isEmpty()) title = "照片";
        try {
            byte[] bytes = file.getBytes();
            if (!validImage(bytes, mime)) throw invalid("照片损坏或与文件扩展名不匹配");
            ActivitySql.lockUser(jdbc, userId);
            if (jdbc.queryForObject("SELECT COUNT(*)" + OWNED, Long.class, userId) >= 50) {
                throw invalid("最多保存 50 张照片，请先删除一张");
            }
            String stored = files.store("PHOTO", extension, bytes);
            long id = ActivitySql.insert(jdbc, """
                    INSERT INTO user_media(user_id,kind,title,mime,storage_path,bytes,duration_ms)
                    VALUES (?,'PHOTO',?,?,?,?,0)
                    """, userId, title, mime, stored, bytes.length);
            return new Photo(id, title, mime, bytes.length, null);
        } catch (IOException e) {
            throw new ApiException(50001, 500, "照片保存失败，请重试");
        }
    }

    PrivateMedia.Stream stream(long userId, long id) {
        return jdbc.query("SELECT storage_path,mime" + OWNED + " AND id=?", (rs, i) -> files.open("PHOTO", rs.getString("storage_path"),
                rs.getString("mime")), userId, id).stream().findFirst().orElseThrow(ActivitySql::missing);
    }

    AiModelClient.Image image(long userId, long id) {
        var photo = stream(userId, id);
        try (var input = photo.resource().getInputStream()) {
            return new AiModelClient.Image(input.readAllBytes(), photo.mime());
        } catch (IOException e) {
            throw ActivitySql.missing();
        }
    }

    private static boolean validImage(byte[] bytes, String mime) {
        if ("image/webp".equals(mime)) return validWebp(bytes);
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) return false;
            var reader = readers.next();
            try {
                reader.setInput(input);
                return mime.equals("image/" + reader.getFormatName().toLowerCase(Locale.ROOT))
                        && reader.getWidth(0) > 0 && reader.getHeight(0) > 0;
            } finally {
                reader.dispose();
            }
        } catch (IOException | IllegalArgumentException e) {
            return false;
        }
    }

    // WebP uses RIFF chunk lengths and padding. Validate the envelope without decoding large photos.
    private static boolean validWebp(byte[] bytes) {
        if (bytes.length < 20 || !"RIFF".equals(tag(bytes, 0)) || !"WEBP".equals(tag(bytes, 8))) return false;
        var riff = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if (riff.getInt(4) != bytes.length - 8) return false;
        boolean image = false;
        int offset = 12;
        while (offset <= bytes.length - 8) {
            String kind = tag(bytes, offset);
            int size = riff.getInt(offset + 4);
            if (size < 0 || size > bytes.length - offset - 8) return false;
            int data = offset + 8;
            image |= switch (kind) {
                case "VP8 " -> size >= 10 && bytes[data + 3] == (byte) 0x9d && bytes[data + 4] == 1 && bytes[data + 5] == 0x2a;
                case "VP8L" -> size >= 5 && bytes[data] == 0x2f;
                case "ANMF" -> size >= 32;
                default -> false;
            };
            offset = data + size + (size & 1);
        }
        return image && offset == bytes.length;
    }

    private static String tag(byte[] bytes, int offset) {
        return new String(bytes, offset, 4, StandardCharsets.US_ASCII);
    }

    private static ApiException invalid(String message) {
        return ApiException.invalidMedia(message);
    }
}

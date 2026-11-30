package com.pixroom.activity;

import com.pixroom.common.config.AppProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** 软删清理：超过 1 天的 BOOK 清章节正文，过期未到的 AUDIO/PHOTO 保持原样。 */
class PrivateMediaTest {

    @TempDir
    Path storage;

    @Test
    void purgeDeletedClearsOldBooksButKeepsRecentMedia() {
        ActivityTestSupport.Db db = ActivityTestSupport.db("private-media");
        JdbcTemplate jdbc = db.jdbc();
        ActivityTestSupport.seedOwner(jdbc, 7L, 70L);
        jdbc.update("""
                INSERT INTO user_media(id,user_id,kind,title,mime,storage_path,bytes,duration_ms,deleted_at)
                VALUES (100,7,'BOOK','旧书','text/plain','',10,0,NOW(3) - INTERVAL '2' DAY)
                """);
        jdbc.update("INSERT INTO book(id,user_id,format,deleted_at) VALUES (100,7,'txt',NOW(3) - INTERVAL '2' DAY)");
        jdbc.update("""
                INSERT INTO book_chapter(book_id,chapter_index,title,content,char_count)
                VALUES (100,0,'第一章','正文内容',4)
                """);
        jdbc.update("""
                INSERT INTO user_media(id,user_id,kind,title,mime,storage_path,bytes,duration_ms,deleted_at)
                VALUES (101,7,'PHOTO','新删照片','image/jpeg','keep.jpg',10,0,NOW(3) - INTERVAL '1' HOUR)
                """);
        AppProperties properties = new AppProperties("http://127.0.0.1:5173", "secret", "data-secret",
                7, storage.toString(), 5_242_880);

        new PrivateMedia(jdbc, properties).purgeDeleted();

        assertThat(jdbc.queryForObject("SELECT content FROM book_chapter WHERE book_id=100", String.class))
                .isEmpty();
        assertThat(jdbc.queryForObject("SELECT storage_path FROM user_media WHERE id=100", String.class))
                .isEmpty();
        assertThat(jdbc.queryForObject("SELECT storage_path FROM user_media WHERE id=101", String.class))
                .isEqualTo("keep.jpg");
    }
}

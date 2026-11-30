package com.pixroom.activity;

import com.pixroom.common.config.AppProperties;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.UUID;

@Service
public class PrivateMedia {
    record Stream(FileSystemResource resource, String mime) {}
    private record Deleted(long id, String kind, String name) {}
    private final JdbcTemplate jdbc;
    private final Path root;

    public PrivateMedia(JdbcTemplate jdbc, AppProperties properties) {
        this.jdbc = jdbc;
        this.root = Path.of(properties.storageRoot()).toAbsolutePath().normalize();
    }

    String store(String kind, String extension, byte[] bytes) throws IOException {
        String name = UUID.randomUUID() + "." + extension;
        Path path = path(kind, name);
        Files.createDirectories(path.getParent());
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) removeFile(path);
            }
        });
        Files.write(path, bytes, StandardOpenOption.CREATE_NEW);
        return name;
    }

    Stream open(String kind, String name, String mime) {
        var resource = new FileSystemResource(path(kind, name));
        if (!resource.isReadable()) throw ActivitySql.missing();
        return new Stream(resource, mime);
    }

    @Transactional
    public void delete(long userId, long id) {
        ActivitySql.lockUser(jdbc, userId);
        var kind = jdbc.query("SELECT kind FROM user_media WHERE user_id=? AND id=? AND deleted_at IS NULL",
                (rs, i) -> rs.getString(1), userId, id).stream().findFirst().orElseThrow(ActivitySql::missing);
        jdbc.update("UPDATE user_media SET deleted_at=NOW(3) WHERE id=?", id);
        jdbc.update("""
                UPDATE shared_activity SET state='CANCELLED',ended_at=NOW(3)
                WHERE user_id=? AND ref_id=? AND state='RUNNING'
                """, userId, id);
        if ("BOOK".equals(kind)) {
            jdbc.update("UPDATE book SET deleted_at=NOW(3) WHERE id=?", id);
            jdbc.update("UPDATE book_chapter SET deleted_at=NOW(3) WHERE book_id=?", id);
        }
        if ("PHOTO".equals(kind)) jdbc.update("DELETE FROM photo_interpretation WHERE photo_id=?", id);
        jdbc.update("""
                UPDATE pet_memory m JOIN activity_reflection r ON r.memory_id=m.id
                JOIN shared_activity a ON a.id=r.activity_id
                SET m.source_ref=NULL WHERE a.user_id=? AND a.ref_id=?
                """, userId, id);
    }

    @Scheduled(fixedDelay = 3_600_000)
    @Transactional
    public void purgeDeleted() {
        // 软删超 1 天的媒体清理物理文件；BOOK 没有物理文件，清空章节正文与 storage_path。
        var deleted = jdbc.query("""
                SELECT id,kind,storage_path FROM user_media WHERE kind IN ('AUDIO','PHOTO','BOOK')
                AND deleted_at < NOW(3) - INTERVAL '1' DAY AND (storage_path <> '' OR kind='BOOK') LIMIT 200
                """, (rs, i) -> new Deleted(rs.getLong(1), rs.getString(2), rs.getString(3)));
        for (var file : deleted) {
            if ("BOOK".equals(file.kind)) {
                jdbc.update("UPDATE book_chapter SET content='' WHERE book_id=?", file.id);
                jdbc.update("UPDATE user_media SET storage_path='' WHERE id=?", file.id);
            } else if (removeFile(path(file.kind, file.name))) {
                jdbc.update("UPDATE user_media SET storage_path='' WHERE id=?", file.id);
            }
        }
    }

    private Path path(String kind, String name) {
        return root.resolve("AUDIO".equals(kind) ? "private-audio" : "private-photos").resolve(name);
    }

    private static boolean removeFile(Path path) {
        try {
            Files.deleteIfExists(path);
            return true;
        } catch (IOException e) {
            org.slf4j.LoggerFactory.getLogger(PrivateMedia.class).warn("清理私有媒体失败", e);
            return false;
        }
    }
}

package com.pixroom.common.storage;

import com.pixroom.common.config.AppProperties;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

/**
 * 本地磁盘存储：按 yyyy/MM 分目录，随机文件名，路径不对外暴露。
 */
@Component
public class LocalFileStorage {

    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("yyyy/MM");

    private final Path root;

    public LocalFileStorage(AppProperties properties) {
        this.root = Path.of(properties.storageRoot()).toAbsolutePath().normalize();
        try {
            Files.createDirectories(root);
        } catch (IOException e) {
            throw new UncheckedIOException("无法创建上传目录: " + root, e);
        }
    }

    public String store(byte[] bytes, String extension) {
        String relative = MONTH.format(LocalDate.now()) + "/" + UUID.randomUUID().toString().replace("-", "") + "." + extension;
        Path target = root.resolve(relative).normalize();
        if (!target.startsWith(root)) {
            throw new IllegalArgumentException("非法存储路径");
        }
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, bytes, StandardOpenOption.CREATE_NEW);
            return relative;
        } catch (IOException e) {
            throw new UncheckedIOException("写入文件失败", e);
        }
    }

    public Path resolve(String relative) {
        Path target = root.resolve(relative).normalize();
        if (!target.startsWith(root)) {
            throw new IllegalArgumentException("非法存储路径");
        }
        return target;
    }
}

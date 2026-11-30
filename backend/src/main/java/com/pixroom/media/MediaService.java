package com.pixroom.media;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.pixroom.common.config.AppProperties;
import com.pixroom.common.exception.ApiException;
import com.pixroom.common.storage.LocalFileStorage;
import com.pixroom.media.entity.MediaAsset;
import com.pixroom.media.mapper.MediaAssetMapper;
import com.pixroom.media.vo.MediaVO;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;

@Service
public class MediaService {

    private static final int MAX_DIMENSION = 4096;
    private static final int TARGET_MAX = 1600;

    private final MediaAssetMapper mediaMapper;
    private final LocalFileStorage storage;
    private final AppProperties properties;

    public MediaService(MediaAssetMapper mediaMapper, LocalFileStorage storage, AppProperties properties) {
        this.mediaMapper = mediaMapper;
        this.storage = storage;
        this.properties = properties;
    }

    @Transactional
    public MediaVO store(long userId, MultipartFile file, String kind) {
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest("请选择要上传的图片");
        }
        if (file.getSize() > properties.maxUploadBytes()) {
            throw ApiException.fileTooLarge();
        }
        byte[] raw;
        try {
            raw = file.getBytes();
        } catch (IOException e) {
            throw ApiException.badRequest("读取文件失败");
        }
        String detected = detectType(raw);
        if (detected == null) {
            throw ApiException.unsupportedType();
        }
        BufferedImage image;
        try {
            image = ImageIO.read(new ByteArrayInputStream(raw));
        } catch (IOException e) {
            throw ApiException.badRequest("图片已损坏或无法解析");
        }
        if (image == null) {
            throw ApiException.unsupportedType();
        }
        if (image.getWidth() > MAX_DIMENSION || image.getHeight() > MAX_DIMENSION) {
            throw ApiException.badRequest("图片尺寸不能超过 4096×4096");
        }
        BufferedImage normalized = normalize(image);
        byte[] encoded;
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(normalized, "png", out);
            encoded = out.toByteArray();
        } catch (IOException e) {
            throw ApiException.badRequest("图片处理失败");
        }
        String relative = storage.store(encoded, "png");
        MediaAsset asset = new MediaAsset();
        asset.setOwnerId(userId);
        asset.setKind(normalizeKind(kind));
        asset.setStoragePath(relative);
        asset.setMime("image/png");
        asset.setWidth(normalized.getWidth());
        asset.setHeight(normalized.getHeight());
        asset.setBytes(encoded.length);
        asset.setSha256(sha256(encoded));
        asset.setVisibility("PUBLIC");
        asset.setStatus("ACTIVE");
        asset.setCreatedAt(LocalDateTime.now());
        mediaMapper.insert(asset);
        return new MediaVO(asset.getId(), "/media/" + asset.getId(), asset.getWidth(), asset.getHeight(), asset.getMime());
    }

    public MediaFile load(long mediaId, Long viewerId) {
        MediaAsset asset = mediaMapper.selectById(mediaId);
        if (asset == null || !"ACTIVE".equals(asset.getStatus())) {
            throw ApiException.notFound("图片不存在");
        }
        if ("PRIVATE".equals(asset.getVisibility()) && (viewerId == null || !viewerId.equals(asset.getOwnerId()))) {
            throw ApiException.forbidden();
        }
        Resource resource;
        String path = asset.getStoragePath();
        if (path.startsWith("seed/")) {
            resource = new ClassPathResource("static/seed/" + path.substring("seed/".length()));
        } else {
            resource = new FileSystemResource(storage.resolve(path));
        }
        if (!resource.exists()) {
            throw ApiException.notFound("图片文件不存在");
        }
        return new MediaFile(resource, asset.getMime(), "media-" + mediaId + ".png");
    }

    @Transactional
    public void delete(long userId, long mediaId) {
        MediaAsset asset = mediaMapper.selectById(mediaId);
        if (asset == null || !asset.getOwnerId().equals(userId)) {
            throw ApiException.notFound("图片不存在");
        }
        asset.setStatus("DELETED");
        mediaMapper.updateById(asset);
    }

    public MediaAsset requireOwned(long userId, long mediaId) {
        MediaAsset asset = mediaMapper.selectById(mediaId);
        if (asset == null || !"ACTIVE".equals(asset.getStatus()) || !asset.getOwnerId().equals(userId)) {
            throw ApiException.badRequest("图片不存在或不属于当前用户");
        }
        return asset;
    }

    public MediaAsset find(long mediaId) {
        return mediaMapper.selectOne(Wrappers.<MediaAsset>lambdaQuery()
                .eq(MediaAsset::getId, mediaId)
                .eq(MediaAsset::getStatus, "ACTIVE"));
    }

    private BufferedImage normalize(BufferedImage source) {
        int width = source.getWidth();
        int height = source.getHeight();
        double scale = Math.min(1.0, (double) TARGET_MAX / Math.max(width, height));
        int targetWidth = Math.max(1, (int) Math.round(width * scale));
        int targetHeight = Math.max(1, (int) Math.round(height * scale));
        BufferedImage canvas = new BufferedImage(targetWidth, targetHeight, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = canvas.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(source, 0, 0, targetWidth, targetHeight, null);
        } finally {
            g.dispose();
        }
        return canvas;
    }

    private String detectType(byte[] bytes) {
        if (bytes.length >= 8
                && (bytes[0] & 0xFF) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47) {
            return "image/png";
        }
        if (bytes.length >= 3 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        return null;
    }

    private String normalizeKind(String kind) {
        if (kind == null) {
            return "POST";
        }
        return switch (kind.toUpperCase()) {
            case "AVATAR", "ROOM_SNAPSHOT" -> kind.toUpperCase();
            default -> "POST";
        };
    }

    private String sha256(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(bytes));
        } catch (Exception e) {
            return "0".repeat(64);
        }
    }
}

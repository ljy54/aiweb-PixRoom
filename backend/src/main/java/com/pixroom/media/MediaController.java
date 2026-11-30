package com.pixroom.media;

import com.pixroom.common.api.Result;
import com.pixroom.common.auth.PublicApi;
import com.pixroom.media.vo.MediaVO;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;

@RestController
public class MediaController {

    private final MediaService mediaService;

    public MediaController(MediaService mediaService) {
        this.mediaService = mediaService;
    }

    @PostMapping("/api/media")
    public Result<MediaVO> upload(@RequestAttribute("userId") Long userId,
                                  @RequestParam("file") MultipartFile file,
                                  @RequestParam(value = "kind", defaultValue = "POST") String kind) {
        return Result.ok(mediaService.store(userId, file, kind));
    }

    @PublicApi
    @GetMapping("/media/{id:\\d+}")
    public ResponseEntity<Resource> read(@PathVariable("id") Long id,
                                         @RequestAttribute(value = "userId", required = false) Long userId) {
        MediaFile file = mediaService.load(id, userId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.mime()))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(7)).cachePublic())
                .body(file.resource());
    }

    @DeleteMapping("/api/media/{id}")
    public Result<Void> delete(@RequestAttribute("userId") Long userId, @PathVariable("id") Long id) {
        mediaService.delete(userId, id);
        return Result.ok();
    }
}
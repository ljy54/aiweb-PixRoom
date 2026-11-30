package com.pixroom.activity;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pixroom.common.api.Result;
import com.pixroom.common.exception.ApiException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;

@RestController
@RequestMapping("/api")
public class SharedActivityController {
    private final AudioLibrary audio;
    private final BookLibrary books;
    private final PhotoLibrary photos;
    private final PrivateMedia media;
    private final SharedActivities activities;
    private final ActivityModels models;
    private final ObjectMapper json;
    private final Executor executor;

    public SharedActivityController(AudioLibrary audio, BookLibrary books, PhotoLibrary photos, PrivateMedia media, SharedActivities activities,
                                    ActivityModels models, ObjectMapper json,
                                    @Qualifier("applicationTaskExecutor") Executor executor) {
        this.audio = audio;
        this.books = books;
        this.photos = photos;
        this.media = media;
        this.activities = activities;
        this.models = models;
        this.json = json;
        this.executor = executor;
    }

    public record Start(String kind, long refId, long positionMs, Integer chapterIndex, String scene,
                        Long previousId, boolean sameConstellation) {}
    public record See(String source, String snapshotBase64, Long photoMediaId) {}
    public record SaveInterpretation(Long analysisId, String comment) {}
    public record AnswerDone(String answer, ActivityModels.Tts tts, com.pixroom.ai.AiModelClient.TokenUsage usage) {}

    @GetMapping("/library")
    public Result<Map<String, List<?>>> library(@RequestAttribute("userId") long userId) {
        return Result.ok(Map.of("audio", audio.list(userId), "books", books.list(userId), "photos", photos.list(userId)));
    }

    @GetMapping("/library/photos")
    public Result<List<PhotoLibrary.Photo>> photos(@RequestAttribute("userId") long userId) {
        return Result.ok(photos.list(userId));
    }

    @PostMapping("/library/photos")
    public Result<PhotoLibrary.Photo> uploadPhoto(@RequestAttribute("userId") long userId, @RequestParam("file") MultipartFile file) {
        return Result.ok(photos.upload(userId, file));
    }

    @GetMapping("/library/photos/{id}/content")
    public ResponseEntity<Resource> photo(@RequestAttribute("userId") long userId, @PathVariable long id) {
        return privateFile(photos.stream(userId, id));
    }

    @GetMapping("/library/photos/{id}/interpretations")
    public Result<PhotoLibrary.History> photoHistory(@RequestAttribute("userId") long userId, @PathVariable long id,
                                                   @RequestParam(required = false) Long beforeId) {
        return Result.ok(photos.history(userId, id, beforeId));
    }

    @PostMapping("/library/photos/{id}/interpretations")
    public Result<PhotoLibrary.Interpretation> saveInterpretation(@RequestAttribute("userId") long userId,
            @PathVariable long id, @RequestBody SaveInterpretation request) {
        return Result.ok(photos.saveInterpretation(userId, id, request.analysisId, request.comment));
    }

    @DeleteMapping("/library/photos/{id}/interpretations/{interpretationId}")
    public ResponseEntity<Void> deleteInterpretation(@RequestAttribute("userId") long userId, @PathVariable long id,
                                                     @PathVariable long interpretationId) {
        photos.deleteInterpretation(userId, id, interpretationId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/library/books")
    public Result<List<BookLibrary.Book>> books(@RequestAttribute("userId") long userId) {
        return Result.ok(books.list(userId));
    }

    @PostMapping("/library/books")
    public Result<BookLibrary.Book> uploadBook(@RequestAttribute("userId") long userId,
                                              @RequestParam("file") MultipartFile file) {
        return Result.ok(books.upload(userId, file));
    }

    @GetMapping("/library/books/{id}/chapters/{index}")
    public Result<BookLibrary.Chapter> chapter(@RequestAttribute("userId") long userId, @PathVariable long id,
                                              @PathVariable int index) {
        return Result.ok(books.chapter(userId, id, index, false));
    }

    @GetMapping("/library/books/{id}/progress")
    public Result<SharedActivities.Bookmark> bookmark(@RequestAttribute("userId") long userId, @PathVariable long id) {
        return Result.ok(activities.bookmark(userId, id));
    }

    @GetMapping("/library/audio")
    public Result<List<AudioLibrary.Audio>> list(@RequestAttribute("userId") long userId) {
        return Result.ok(audio.list(userId));
    }

    @PostMapping("/library/audio")
    public Result<AudioLibrary.Audio> upload(@RequestAttribute("userId") long userId,
            @RequestParam("file") MultipartFile file, @RequestParam(required = false) String title) {
        return Result.ok(audio.upload(userId, file, title));
    }

    @DeleteMapping("/library/{id}")
    public ResponseEntity<Void> delete(@RequestAttribute("userId") long userId, @PathVariable long id) {
        media.delete(userId, id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/library/audio/{id}/stream")
    public ResponseEntity<Resource> stream(@RequestAttribute("userId") long userId, @PathVariable long id) {
        return privateFile(audio.stream(userId, id));
    }

    private ResponseEntity<Resource> privateFile(PrivateMedia.Stream file) {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(file.mime()))
                .cacheControl(CacheControl.noStore()).header("X-Content-Type-Options", "nosniff").body(file.resource());
    }

    @PostMapping("/activities")
    public Result<SharedActivities.Activity> start(@RequestAttribute("userId") long userId, @RequestBody Start request) {
        if ("READ".equals(request.kind)) {
            return Result.ok(activities.startReading(userId, request.refId, request.chapterIndex, request.scene));
        }
        if ("STARGAZE".equals(request.kind)) {
            return Result.ok(activities.startStargazing(userId, request.previousId, request.sameConstellation));
        }
        if (!"LISTEN".equals(request.kind)) throw ApiException.badRequest("暂不支持该活动");
        return Result.ok(activities.start(userId, request.refId, request.positionMs));
    }

    @GetMapping("/activities/active")
    public Result<SharedActivities.Activity> active(@RequestAttribute("userId") long userId) {
        return Result.ok(activities.active(userId));
    }

    @GetMapping("/activities/resume")
    public Result<SharedActivities.Activity> resume(@RequestAttribute("userId") long userId) {
        return Result.ok(activities.resume(userId));
    }

    @GetMapping("/activities/{id}")
    public Result<SharedActivities.Activity> get(@RequestAttribute("userId") long userId, @PathVariable long id) {
        return Result.ok(activities.get(userId, id));
    }

    @PostMapping("/activities/{id}/heartbeat")
    public Result<Void> heartbeat(@RequestAttribute("userId") long userId, @PathVariable long id) {
        activities.heartbeat(userId, id);
        return Result.ok();
    }

    @PostMapping("/activities/{id}/position")
    public Result<Void> position(@RequestAttribute("userId") long userId, @PathVariable long id,
                                 @RequestBody SharedActivities.Position request) {
        activities.position(userId, id, request);
        return Result.ok();
    }

    @PostMapping("/activities/{id}/cancel")
    public Result<Void> cancel(@RequestAttribute("userId") long userId, @PathVariable long id,
                               @RequestParam(required = false) Long positionMs,
                               @RequestParam(required = false) Long elapsedMs,
                               @RequestParam(required = false) Integer chapterIndex,
                               @RequestParam(required = false) Integer paragraphIndex) {
        activities.cancel(userId, id, positionMs, elapsedMs, chapterIndex, paragraphIndex);
        return Result.ok();
    }

    @PostMapping("/activities/{id}/cue")
    public Result<ActivityModels.Reply> cue(@RequestAttribute("userId") long userId, @PathVariable long id,
                                           @RequestBody SharedActivities.Cue request) {
        return Result.ok(activities.cue(userId, id, request));
    }

    @PostMapping("/activities/{id}/end")
    public Result<ActivityModels.Reply> end(@RequestAttribute("userId") long userId, @PathVariable long id,
                                           @RequestBody SharedActivities.Finish request) {
        return Result.ok(activities.finish(userId, id, request));
    }

    @PostMapping("/activities/{id}/story")
    public Result<SharedActivities.Story> story(@RequestAttribute("userId") long userId, @PathVariable long id,
                                                @RequestBody SharedActivities.StoryRequest request) {
        return Result.ok(activities.story(userId, id, request));
    }

    @PostMapping(value = "/activities/{id}/ask", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<SseEmitter> ask(@RequestAttribute("userId") long userId, @PathVariable long id,
                                          @RequestBody SharedActivities.Question body) {
        var question = body.requestId() == null
                ? new SharedActivities.Question(body.question(), body.chapterIndex(), body.paragraphIndex(), UUID.randomUUID())
                : body;
        var emitter = new SseEmitter(14_000L);
        var disconnected = new AtomicBoolean();
        emitter.onCompletion(() -> disconnected.set(true));
        emitter.onError(error -> disconnected.set(true));
        emitter.onTimeout(emitter::complete);
        BiConsumer<String, Object> send = (event, data) -> {
            if (disconnected.get()) return;
            try {
                emitter.send(SseEmitter.event().name(event).data(json.writeValueAsString(data)));
            } catch (IOException | IllegalStateException e) {
                disconnected.set(true);
            }
        };
        executor.execute(() -> {
            try {
                var answer = activities.ask(userId, id, question, text -> send.accept("delta", Map.of("text", text)));
                send.accept("done", new AnswerDone(answer.answer(), answer.tts(), answer.usage()));
            } catch (ApiException e) {
                send.accept("error", Map.of("code", e.getCode(), "message", e.getMessage()));
            } catch (RuntimeException e) {
                org.slf4j.LoggerFactory.getLogger(SharedActivityController.class).error("读书问答失败", e);
                send.accept("error", Map.of("code", 50001, "message", "这次问答没有完成，可以重试"));
            } finally {
                emitter.complete();
            }
        });
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("X-Accel-Buffering", "no").body(emitter);
    }

    @PostMapping("/ai/see")
    public Result<ActivityModels.VisionReply> see(@RequestAttribute("userId") long userId, @RequestBody See request) {
        if ("ROOM".equals(request.source)) {
            return Result.ok(models.see(userId, null, ActivityModels.snapshot(request.snapshotBase64)));
        }
        if ("PHOTO".equals(request.source) && request.photoMediaId != null) {
            return Result.ok(models.see(userId, request.photoMediaId, photos.image(userId, request.photoMediaId)));
        }
        throw ApiException.badRequest("请选择房间截图或我的照片");
    }
}

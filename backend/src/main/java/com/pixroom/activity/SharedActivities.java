package com.pixroom.activity;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pixroom.ai.AiModelClient;
import com.pixroom.common.exception.ApiException;
import com.pixroom.life.LifeRuntimeService;
import com.pixroom.pet.PetDiaryService;
import com.pixroom.pet.PetLifeService;
import com.pixroom.pet.PetMemoryService;
import com.pixroom.pet.PetRelationshipService;
import com.pixroom.pet.PetService;
import com.pixroom.pet.dto.DiaryCreateRequest;
import com.pixroom.world.WorldService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.function.Supplier;

@Service
public class SharedActivities {
    public record Activity(long activityId, String kind, String state, AudioLibrary.Audio song,
                           long positionMs, long elapsedMs, boolean paused, String petCue, String modelNotice,
                           Reading reading, Sky sky) {}
    public record Reading(BookLibrary.Book book, BookLibrary.Chapter chapter, int paragraphIndex, String scene) {}
    public record Sky(int seed, String constellation, String dayPhase, String weather, long serverTime) {}
    public record StoryRequest(String constellation, String dayPhase, String weather) {}
    public record Story(String constellation, String story, ActivityModels.Tts tts) {}
    public record Bookmark(int chapterIndex, int paragraphIndex, String state) {}
    public record Position(long positionMs, long elapsedMs, boolean paused, Integer chapterIndex,
                           Integer paragraphIndex, String scene, Sky sky) {
        Position(long positionMs, long elapsedMs, boolean paused) {
            this(positionMs, elapsedMs, paused, null, null, null, null);
        }
    }
    public record Cue(String cue, long elapsedMs, long positionMs, String snapshotBase64) {}
    public record Finish(long elapsedMs, long positionMs, boolean completed, Integer chapterIndex, Integer paragraphIndex) {}
    public record Question(String question, int chapterIndex, int paragraphIndex, UUID requestId) {}

    private record Session(long id, long userId, long refId, String kind, Integer chapterIndex,
                           String state, Position progress, boolean requested) {
        boolean reading() { return "READ".equals(kind); }
        boolean listening() { return "LISTEN".equals(kind); }
        boolean stargazing() { return "STARGAZE".equals(kind); }
    }
    private record OwnerActivity(long userId, long id) {}
    private record PendingQuestion(Question question, CompletableFuture<ActivityModels.Answer> answer) {}
    private record QuestionEvent(Question question, ActivityModels.Answer answer) {}
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final ObjectMapper json;
    private final AudioLibrary audio;
    private final BookLibrary books;
    private final ActivityModels models;
    private final PetService pets;
    private final PetLifeService life;
    private final PetMemoryService memories;
    private final PetDiaryService diaries;
    private final PetRelationshipService relationships;
    private final LifeRuntimeService runtime;
    private final WorldService world;
    private static final List<String> CONSTELLATIONS = List.of("仙后座", "天鹅座", "猎户座", "小熊座", "天琴座", "天蝎座");
    private final Set<OwnerActivity> modelInFlight = ConcurrentHashMap.newKeySet();
    private final Map<OwnerActivity, PendingQuestion> questions = new ConcurrentHashMap<>();

    public SharedActivities(JdbcTemplate jdbc, TransactionTemplate tx, ObjectMapper json, AudioLibrary audio,
                            BookLibrary books, ActivityModels models, PetService pets, PetLifeService life, PetMemoryService memories,
                            PetDiaryService diaries, PetRelationshipService relationships, LifeRuntimeService runtime,
                            WorldService world) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.json = json;
        this.audio = audio;
        this.books = books;
        this.models = models;
        this.pets = pets;
        this.life = life;
        this.memories = memories;
        this.diaries = diaries;
        this.relationships = relationships;
        this.runtime = runtime;
        this.world = world;
    }

    Activity start(long userId, long mediaId, long resumePosition) {
        String notice = models.preflight(userId);
        return tx.execute(status -> {
            ActivitySql.lockUser(jdbc, userId);
            expire(userId);
            checkNoActive(userId);
            var song = audio.require(userId, mediaId, false);
            var pet = pets.requireOwned(userId);
            long position = clamp(resumePosition, song.durationMs());
            if (position >= song.durationMs()) position = 0;
            var progress = new Position(position, 0, false);
            long id = ActivitySql.insert(jdbc, """
                    INSERT INTO shared_activity(user_id,pet_id,kind,ref_id,state,started_at,last_heartbeat_at,progress_json)
                    VALUES (?,?,'LISTEN',?,'RUNNING',NOW(3),NOW(3),?)
                    """, userId, pet.getId(), mediaId, encode(progress));
            return listeningView(new Session(id, userId, mediaId, "LISTEN", null, "RUNNING", progress, false), song, notice);
        });
    }

    Activity startReading(long userId, long bookId, Integer chapterIndex, String scene) {
        if (chapterIndex == null || chapterIndex < 0) throw ApiException.badRequest("请选择要读的章节");
        String notice = models.preflight(userId);
        return tx.execute(status -> {
            ActivitySql.lockUser(jdbc, userId);
            expire(userId);
            checkNoActive(userId);
            var book = books.require(userId, bookId);
            var chapter = books.chapter(userId, bookId, chapterIndex, false);
            var pet = pets.requireOwned(userId);
            var last = jdbc.query("""
                    SELECT * FROM shared_activity WHERE user_id=? AND kind='READ' AND ref_id=?
                    AND chapter_index=? ORDER BY id DESC LIMIT 1
                    """, sessionMapper(), userId, bookId, chapterIndex).stream().findFirst().orElse(null);
            int paragraph = last != null && "CANCELLED".equals(last.state) ? last.progress.paragraphIndex : 0;
            var progress = readProgress(chapter, paragraph, 0, "GARDEN".equals(scene) ? "GARDEN" : "HOME");
            long id = ActivitySql.insert(jdbc, """
                    INSERT INTO shared_activity(user_id,pet_id,kind,ref_id,chapter_index,state,
                        started_at,last_heartbeat_at,progress_json)
                    VALUES (?,?,'READ',?,?,'RUNNING',NOW(3),NOW(3),?)
                    """, userId, pet.getId(), bookId, chapterIndex, encode(progress));
            return readingView(new Session(id, userId, bookId, "READ", chapterIndex, "RUNNING", progress, false),
                    book, chapter, notice);
        });
    }

    Activity startStargazing(long userId, Long previousId, boolean sameConstellation) {
        var environment = world.environment(userId);
        if (!"NIGHT".equals(environment.phase())) throw ApiException.stateConflict("夜幕降下后才能一起看星星");
        String notice = models.preflight(userId);
        return tx.execute(status -> {
            ActivitySql.lockUser(jdbc, userId);
            expire(userId);
            checkNoActive(userId);
            int seed = ThreadLocalRandom.current().nextInt(1_000_000);
            int index = seed % CONSTELLATIONS.size();
            if (previousId != null) {
                var previous = require(userId, previousId, false);
                if (!previous.stargazing()) throw ApiException.stateConflict("请选择一次观星活动");
                int previousIndex = CONSTELLATIONS.indexOf(previous.progress.sky.constellation);
                if (sameConstellation) index = previousIndex;
                else if (index == previousIndex) index = (index + 1) % CONSTELLATIONS.size();
                seed = seed - seed % CONSTELLATIONS.size() + index;
            }
            var sky = new Sky(seed, CONSTELLATIONS.get(index), environment.phase(), environment.weather(), environment.serverTime());
            var progress = new Position(0, 0, false, null, null, "GARDEN", sky);
            long id = ActivitySql.insert(jdbc, """
                    INSERT INTO shared_activity(user_id,pet_id,kind,state,started_at,last_heartbeat_at,progress_json)
                    VALUES (?,?,'STARGAZE','RUNNING',NOW(3),NOW(3),?)
                    """, userId, pets.requireOwned(userId).getId(), encode(progress));
            return view(new Session(id, userId, 0, "STARGAZE", null, "RUNNING", progress, false), notice);
        });
    }

    Bookmark bookmark(long userId, long bookId) {
        books.require(userId, bookId);
        return jdbc.query("""
                SELECT * FROM shared_activity WHERE user_id=? AND kind='READ' AND ref_id=? ORDER BY id DESC LIMIT 1
                """, sessionMapper(), userId, bookId).stream().findFirst()
                .map(row -> new Bookmark(row.chapterIndex, row.progress.paragraphIndex, row.state)).orElse(null);
    }

    private void checkNoActive(long userId) {
        if (running(userId) != null) throw ApiException.duplicate("小鲸正在参加另一次共同活动，请先结束那次活动");
    }

    Activity active(long userId) {
        expire(userId);
        var row = running(userId);
        return row == null ? null : view(row, models.preflight(userId));
    }

    Activity resume(long userId) {
        return jdbc.query("""
                SELECT a.* FROM shared_activity a JOIN user_media m ON m.id=a.ref_id AND m.deleted_at IS NULL
                WHERE a.user_id=? AND a.kind='LISTEN' AND a.state='CANCELLED' ORDER BY a.id DESC LIMIT 1
                """, sessionMapper(), userId).stream().findFirst().filter(row -> row.progress.positionMs > 0)
                .map(row -> view(row, null)).orElse(null);
    }

    Activity get(long userId, long id) {
        var row = require(userId, id, false);
        return view(row, models.preflight(userId));
    }

    void heartbeat(long userId, long id) {
        if (jdbc.update("""
                UPDATE shared_activity SET last_heartbeat_at=NOW(3) WHERE user_id=? AND id=? AND state='RUNNING'
                AND last_heartbeat_at > NOW(3) - INTERVAL '2' HOUR
                """, userId, id) == 0) {
            require(userId, id, false);
            throw closed();
        }
    }

    void position(long userId, long id, Position progress) {
        tx.executeWithoutResult(status -> {
            var row = require(userId, id, true);
            checkRunning(row);
            if (row.reading()) saveReadingPosition(row, progress.chapterIndex, progress.paragraphIndex, progress.elapsedMs);
            else if (row.listening()) saveProgress(id, progress, audio.require(userId, row.refId, true).durationMs());
        });
    }

    void cancel(long userId, long id, Long position, Long elapsed, Integer chapterIndex, Integer paragraphIndex) {
        tx.executeWithoutResult(status -> {
            var row = require(userId, id, true);
            if (!"RUNNING".equals(row.state)) return;
            if (row.reading()) {
                if (paragraphIndex != null) saveReadingPosition(row, chapterIndex, paragraphIndex,
                        elapsed == null ? row.progress.elapsedMs : elapsed);
            } else if (row.listening() && position != null) {
                long duration = audio.require(userId, row.refId, true).durationMs();
                saveProgress(id, new Position(position, elapsed == null ? row.progress.elapsedMs : elapsed, true), duration);
            }
            transition(id, "CANCELLED", false);
        });
    }

    ActivityModels.Reply cue(long userId, long id, Cue request) {
        if (request.cue == null || !Set.of("OPEN", "MID", "END").contains(request.cue)) {
            throw ApiException.badRequest("听歌反应点不合法");
        }
        return exclusive(userId, id, () -> {
            var row = require(userId, id, false);
            if (!row.listening()) throw ApiException.stateConflict("这不是听歌活动");
            var cached = cached(id, request.cue);
            if (cached != null && !"CANCELLED".equals(row.state)) return cached;
            checkRunning(row);
            var song = audio.require(userId, row.refId, true);
            long position = clamp(request.positionMs, song.durationMs());
            if (("MID".equals(request.cue) && position < song.durationMs() * .45 - 500)
                    || ("END".equals(request.cue) && position < song.durationMs() - 10_500)) {
                throw ApiException.stateConflict("尚未到达这个反应点");
            }
            // 截图不合法时 snapshot() 返回 null：本次 OPEN 自动降级为纯文本，不打断活动。
            var image = "OPEN".equals(request.cue) ? ActivityModels.snapshot(request.snapshotBase64) : null;
            return generate(row, song, request.cue, position, request.elapsedMs, "END".equals(request.cue), image);
        });
    }

    ActivityModels.Reply finish(long userId, long id, Finish request) {
        return exclusive(userId, id, () -> {
            var session = require(userId, id, false);
            if (session.reading()) return finishReading(userId, id, request);
            if (session.stargazing()) return finishStargazing(userId, id, request.completed);
            var row = tx.execute(status -> {
                var current = require(userId, id, true);
                if (!"RUNNING".equals(current.state)) return current;
                var song = audio.require(userId, current.refId, true);
                var progress = new Position(request.positionMs, request.elapsedMs, true);
                saveProgress(id, progress, song.durationMs());
                boolean completed = request.completed && progress.positionMs >= song.durationMs() - 1000;
                transition(id, completed || progress.elapsedMs >= 30_000 ? "ENDED" : "CANCELLED", completed);
                return require(userId, id, false);
            });
            if (!"ENDED".equals(row.state)) return null;
            var result = finished(id);
            if (result != null) return result;
            var song = audio.require(userId, row.refId, true);
            var reply = cached(id, "END");
            if (reply == null) reply = generate(row, song, "END", row.progress.positionMs, row.progress.elapsedMs, row.requested, null);
            var finalReply = reply;
            return tx.execute(status -> {
                require(userId, id, true);
                var existing = finished(id);
                if (existing != null) return existing;
                return recordReflection(row, "HOME", song.title(), "一起听歌", finalReply);
            });
        });
    }

    Story story(long userId, long id, StoryRequest request) {
        return exclusive(userId, id, () -> {
            var row = require(userId, id, false);
            if (!row.stargazing()) throw ApiException.stateConflict("请选择一次观星活动");
            var sky = row.progress.sky;
            if (!sky.constellation.equals(request.constellation) || !sky.dayPhase.equals(request.dayPhase)
                    || !sky.weather.equals(request.weather)) throw ApiException.stateConflict("星图已改变，请重新开始观星");
            var reply = cached(id, "STAR");
            if (reply != null && !"CANCELLED".equals(row.state)) return new Story(sky.constellation, reply.speech(), reply.tts());
            checkRunning(row);
            var generated = models.star(userId, id, sky.constellation, sky.dayPhase, sky.weather);
            tx.executeWithoutResult(status -> {
                checkRunning(require(userId, id, true));
                jdbc.update("""
                        INSERT INTO activity_event(activity_id,type,cue,payload_json,ai_run_id)
                        VALUES (?,'REACTION','STAR',?,?)
                        """, id, encode(generated.reply()), generated.runId());
            });
            return new Story(sky.constellation, generated.reply().speech(), generated.reply().tts());
        });
    }

    private ActivityModels.Reply finishStargazing(long userId, long id, boolean completed) {
        return tx.execute(status -> {
            ActivitySql.lockUser(jdbc, userId);
            var row = require(userId, id, true);
            if ("CANCELLED".equals(row.state)) return null;
            var reply = cached(id, "STAR");
            if ("ENDED".equals(row.state)) return finished(id, reply);
            if (!completed) {
                transition(id, "CANCELLED", false);
                return null;
            }
            if (reply == null) throw ApiException.stateConflict("请先听完星座故事");
            transition(id, "ENDED", true);
            var sky = row.progress.sky;
            world.recordSharedStargazingNight(userId, sky.serverTime);
            return recordReflection(row, "GARDEN", sky.constellation, "一起看星星", reply);
        });
    }

    ActivityModels.Answer ask(long userId, long id, Question request, Consumer<String> delta) {
        String question = request.question == null ? "" : request.question.strip();
        if (request.requestId == null || question.isEmpty() || question.codePointCount(0, question.length()) > 200) {
            throw ApiException.badRequest("请输入 200 字以内的问题");
        }
        var row = require(userId, id, false);
        checkRunning(row);
        if (!row.reading() || request.chapterIndex != row.chapterIndex) throw ApiException.stateConflict("章节不匹配");
        String cue = request.requestId.toString();
        var key = new OwnerActivity(userId, id);
        var pending = new PendingQuestion(request, new CompletableFuture<>());
        var existing = questions.putIfAbsent(key, pending);
        if (existing != null) {
            if (!existing.question.equals(request)) throw ApiException.processing("请等小鲸回答完上一题");
            try {
                var answer = existing.answer.join();
                delta.accept(answer.answer());
                return answer;
            } catch (CompletionException e) {
                if (e.getCause() instanceof RuntimeException failure) throw failure;
                throw e;
            }
        }
        try {
            var saved = jdbc.query("""
                    SELECT payload_json FROM activity_event WHERE activity_id=? AND type='QUESTION' AND cue=?
                    """, (rs, i) -> decode(rs.getString(1), QuestionEvent.class), id, cue).stream().findFirst().orElse(null);
            ActivityModels.Answer answer;
            if (saved != null) {
                if (!saved.question.equals(request)) throw ApiException.stateConflict("提问请求已被使用");
                answer = saved.answer;
                delta.accept(answer.answer());
            } else {
                var book = books.require(userId, row.refId);
                var chapter = books.chapter(userId, row.refId, row.chapterIndex, false);
                int index = request.paragraphIndex;
                if (index < 0 || index >= chapter.paragraphs().size()) throw ApiException.stateConflict("段落不存在");
                var paragraphs = chapter.paragraphs();
                answer = models.readQuestion(userId, id, Map.of(
                        "bookTitle", book.title(), "chapterTitle", chapter.title(), "question", question,
                        "previousParagraph", index == 0 ? "" : paragraphs.get(index - 1),
                        "currentParagraph", paragraphs.get(index),
                        "nextParagraph", index + 1 == paragraphs.size() ? "" : paragraphs.get(index + 1)), delta);
                tx.executeWithoutResult(status -> {
                    checkRunning(require(userId, id, true));
                    jdbc.update("""
                            INSERT INTO activity_event(activity_id,type,cue,payload_json,ai_run_id)
                            VALUES (?,'QUESTION',?,?,?)
                            """, id, cue, encode(new QuestionEvent(request, answer)), answer.runId());
                });
            }
            pending.answer.complete(answer);
            return answer;
        } catch (RuntimeException e) {
            pending.answer.completeExceptionally(e);
            throw e;
        } finally {
            questions.remove(key, pending);
        }
    }

    private ActivityModels.Reply finishReading(long userId, long id, Finish request) {
        var row = tx.execute(status -> {
            var session = require(userId, id, true);
            if (!session.chapterIndex.equals(request.chapterIndex)) throw ApiException.stateConflict("章节不匹配");
            if (!"RUNNING".equals(session.state)) return session;
            if (questions.containsKey(new OwnerActivity(userId, id))) {
                throw ApiException.processing("请等小鲸回答完再结束这一章");
            }
            var chapter = books.chapter(userId, session.refId, session.chapterIndex, true);
            int paragraph = request.paragraphIndex == null ? session.progress.paragraphIndex : request.paragraphIndex;
            var progress = readProgress(chapter, paragraph, request.elapsedMs, session.progress.scene);
            if (request.completed && progress.paragraphIndex != chapter.paragraphs().size() - 1) {
                throw ApiException.stateConflict("请先读到本章最后一段");
            }
            jdbc.update("UPDATE shared_activity SET progress_json=? WHERE id=?", encode(progress), id);
            transition(id, request.completed ? "ENDED" : "CANCELLED", request.completed);
            return require(userId, id, false);
        });
        if (!"ENDED".equals(row.state)) return null;
        var result = finished(id);
        if (result != null) return result;
        var book = books.require(userId, row.refId);
        var chapter = books.chapter(userId, row.refId, row.chapterIndex, false);
        var paragraphs = chapter.paragraphs();
        var keyParagraphs = new java.util.LinkedHashSet<String>();
        for (int index : new int[]{0, paragraphs.size() / 2, paragraphs.size() - 1}) {
            keyParagraphs.add(paragraphs.get(index));
        }
        var context = new LinkedHashMap<String, Object>();
        context.put("bookTitle", book.title());
        context.put("chapterTitle", chapter.title());
        context.put("keyParagraphs", keyParagraphs);
        context.put("elapsedMs", row.progress.elapsedMs);
        context.put("qaCount", jdbc.queryForObject(
                "SELECT COUNT(*) FROM activity_event WHERE activity_id=? AND type='QUESTION'", Long.class, id));
        var generated = models.readEnd(userId, id, context);
        var reply = generated.reply();
        return tx.execute(status -> {
            ActivitySql.lockUser(jdbc, userId);
            require(userId, id, true);
            var existing = finished(id);
            if (existing != null) return existing;
            books.require(userId, row.refId);
            jdbc.update("""
                    INSERT INTO activity_event(activity_id,type,cue,payload_json,ai_run_id)
                    VALUES (?,'REACTION','END',?,?)
                    """, id, encode(reply), generated.runId());
            return recordReflection(row, row.progress.scene, book.title() + " · " + chapter.title(), "一起读书", reply);
        });
    }

    private ActivityModels.Reply recordReflection(Session row, String scene, String title, String label,
                                                   ActivityModels.Reply reply) {
        var event = life.recordSharedActivity(row.userId, row.id, row.kind, scene,
                ActivityModels.clip(title, 80), reply.reflection());
        Long memory = memories.recordSharedActivity(row.userId, row.id, event.id(), row.kind, reply.memoryTitle(), reply.memoryText(),
                row.progress.elapsedMs >= 180_000 ? 3 : 2);
        diaries.createDraft(row.userId, new DiaryCreateRequest(ActivityModels.clip(label + " · " + title, 60),
                reply.reflection(), "CALM", LocalDate.now(ZoneId.of("Asia/Shanghai")), null, null));
        relationships.touchAction(row.userId, row.kind);
        jdbc.update("UPDATE pet SET mood=LEAST(100,mood+3) WHERE user_id=?", row.userId);
        jdbc.update("""
                INSERT INTO activity_reflection(activity_id,kind,summary,memory_id,life_event_id)
                VALUES (?,?,?,?,?)
                """, row.id, row.kind, ActivityModels.clip(reply.reflection(), 100), memory, event.id());
        runtime.memoryAdded(row.userId);
        return reply.withRecords(memory, event.id());
    }

    private void saveReadingPosition(Session row, Integer chapterIndex, Integer paragraph, long elapsed) {
        if (!row.chapterIndex.equals(chapterIndex) || paragraph == null) throw ApiException.stateConflict("章节或段落不匹配");
        var chapter = books.chapter(row.userId, row.refId, row.chapterIndex, true);
        var progress = readProgress(chapter, paragraph, Math.max(elapsed, row.progress.elapsedMs), row.progress.scene);
        jdbc.update("UPDATE shared_activity SET progress_json=? WHERE id=?", encode(progress), row.id);
    }

    private static Position readProgress(BookLibrary.Chapter chapter, int paragraph, long elapsed, String scene) {
        if (paragraph < 0 || paragraph >= chapter.paragraphs().size()) throw ApiException.stateConflict("段落不存在");
        return new Position(0, clamp(elapsed, 7_200_000), false, chapter.index(), paragraph, scene, null);
    }

    private ActivityModels.Reply generate(Session row, AudioLibrary.Audio song, String cue, long position,
                                           long elapsed, boolean completed, AiModelClient.Image image) {
        var generated = models.cue(row.userId, row.id, cue, song.title(), song.durationMs(), position,
                Math.min(7_200_000, Math.max(0, elapsed)), completed, image);
        return tx.execute(status -> {
            var current = require(row.userId, row.id, true);
            if (!row.state.equals(current.state)) throw closed();
            jdbc.update("""
                    INSERT INTO activity_event(activity_id,type,cue,payload_json,ai_run_id)
                    VALUES (?,'REACTION',?,?,?)
                    """, row.id, cue, encode(generated.reply()), generated.runId());
            return generated.reply();
        });
    }

    private <T> T exclusive(long userId, long id, Supplier<T> action) {
        var key = new OwnerActivity(userId, id);
        if (!modelInFlight.add(key)) throw ApiException.processing("活动回应还在处理，请稍后重试");
        try {
            return action.get();
        } finally {
            modelInFlight.remove(key);
        }
    }

    private void saveProgress(long id, Position position, long duration) {
        var safe = new Position(clamp(position.positionMs, duration), clamp(position.elapsedMs, 7_200_000), position.paused);
        jdbc.update("UPDATE shared_activity SET progress_json=? WHERE id=?", encode(safe), id);
    }

    private void transition(long id, String state, boolean completed) {
        jdbc.update("UPDATE shared_activity SET state=?,ended_at=NOW(3),reflection_requested=? WHERE id=?",
                state, completed, id);
    }

    private Session running(long userId) {
        return jdbc.query("SELECT * FROM shared_activity WHERE running_user_id=?", sessionMapper(), userId)
                .stream().findFirst().orElse(null);
    }

    private Session require(long userId, long id, boolean lock) {
        return jdbc.query("SELECT * FROM shared_activity WHERE user_id=? AND id=?" + (lock ? " FOR UPDATE" : ""),
                sessionMapper(), userId, id).stream().findFirst().orElseThrow(ActivitySql::missing);
    }

    private RowMapper<Session> sessionMapper() {
        return (rs, i) -> new Session(rs.getLong("id"), rs.getLong("user_id"), rs.getLong("ref_id"),
                rs.getString("kind"), rs.getObject("chapter_index", Integer.class),
                rs.getString("state"), decode(rs.getString("progress_json"), Position.class),
                rs.getBoolean("reflection_requested"));
    }

    private Activity view(Session row, String notice) {
        if (row.reading()) return readingView(row, books.require(row.userId, row.refId),
                books.chapter(row.userId, row.refId, row.chapterIndex, false), notice);
        if (row.stargazing()) return new Activity(row.id, "STARGAZE", row.state, null, 0, 0, false, "look_up",
                notice, null, row.progress.sky);
        return listeningView(row, audio.require(row.userId, row.refId, true), notice);
    }

    private Activity listeningView(Session row, AudioLibrary.Audio song, String notice) {
        return new Activity(row.id, "LISTEN", row.state, song, row.progress.positionMs,
                row.progress.elapsedMs, row.progress.paused, "sit", notice, null, null);
    }

    private Activity readingView(Session row, BookLibrary.Book book, BookLibrary.Chapter chapter, String notice) {
        return new Activity(row.id, "READ", row.state, null, 0, row.progress.elapsedMs, false, "read", notice,
                new Reading(book, chapter, row.progress.paragraphIndex, row.progress.scene), null);
    }

    private ActivityModels.Reply cached(long id, String cue) {
        return jdbc.query("SELECT payload_json FROM activity_event WHERE activity_id=? AND type='REACTION' AND cue=?",
                (rs, i) -> decode(rs.getString(1), ActivityModels.Reply.class), id, cue).stream().findFirst().orElse(null);
    }

    private ActivityModels.Reply finished(long id) {
        return finished(id, cached(id, "END"));
    }

    private ActivityModels.Reply finished(long id, ActivityModels.Reply reply) {
        if (reply == null) return null;
        return jdbc.query("SELECT memory_id,life_event_id FROM activity_reflection WHERE activity_id=?",
                (rs, i) -> reply.withRecords(rs.getObject(1, Long.class), rs.getLong(2)), id).stream().findFirst().orElse(null);
    }

    @Scheduled(fixedDelay = 60_000)
    public void expireStale() {
        jdbc.update(EXPIRE);
    }

    private static final String EXPIRE = """
            UPDATE shared_activity SET state='CANCELLED',ended_at=NOW(3)
            WHERE state='RUNNING' AND last_heartbeat_at <= NOW(3) - INTERVAL '2' HOUR
            """;

    private void expire(long userId) {
        jdbc.update(EXPIRE + " AND user_id=?", userId);
    }

    private static void checkRunning(Session row) {
        if (!"RUNNING".equals(row.state)) throw closed();
    }

    private static ApiException closed() {
        return new ApiException(40901, 409, "这次共同活动已经结束，请重新开始");
    }

    private static long clamp(long value, long max) {
        return Math.min(max, Math.max(0, value));
    }

    private String encode(Object value) {
        try { return json.writeValueAsString(value); }
        catch (JsonProcessingException e) { throw new IllegalStateException(e); }
    }

    private <T> T decode(String value, Class<T> type) {
        try { return json.readValue(value, type); }
        catch (JsonProcessingException e) { throw new IllegalStateException(e); }
    }
}

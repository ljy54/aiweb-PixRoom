package com.pixroom.pet;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.pixroom.common.exception.ApiException;
import com.pixroom.life.LifeRuntimeService;
import com.pixroom.pet.dto.MemoryCreateRequest;
import com.pixroom.pet.entity.Pet;
import com.pixroom.pet.entity.PetMemory;
import com.pixroom.pet.mapper.PetMapper;
import com.pixroom.pet.mapper.PetMemoryMapper;
import com.pixroom.pet.vo.PetMemoryVO;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.pixroom.pet.MemoryPolicy.*;

@Service
public class PetMemoryService {

    /** 送进提示词的一条记忆。 */
    public record MemoryHit(Long id, String type, String content, int importance,
                            LocalDateTime createdAt, double score, String tier, long rowVersion) {
        public MemoryHit(Long id, String type, String content, int importance, LocalDateTime createdAt, double score) {
            this(id, type, content, importance, createdAt, score, LONG_TERM, 0);
        }

        public MemorySources.Ref source() {
            return new MemorySources.Ref("MEMORY", id, rowVersion);
        }
    }

    public record Page(List<PetMemoryVO> items, String nextCursor) {}
    public record Summary(long active, long archived, long invalid, long aiReadable, long pinned) {}

    private static final Set<String> TYPES = Set.of("GOAL", "PREFERENCE", "EVENT", "FACT");
    private static final int MAX_CONTENT = 500;
    private static final int SCAN_SIZE = 256;
    private static final int CORE_SIZE = 6;
    private static final int CORE_CHARS = 600;
    private static final Comparator<MemoryHit> RANK = Comparator.comparingDouble(MemoryHit::score)
            .thenComparing(MemoryHit::id);

    private static final Pattern PREFERENCE = Pattern.compile("(?:我|本人)(不喜欢|喜欢|爱|讨厌)([^。！？!?，,；;、\n]{1,60})");
    private static final Pattern WANT = Pattern.compile("(?:我)(想要|希望|计划|打算)([^。！？!?，,；;、\n]{1,60})");
    private static final Pattern GOAL = Pattern.compile("(?:我的目标|我的计划)(?:是)?([^。！？!?，,；;、\n]{1,60})");
    private static final Pattern FACT = Pattern.compile("(?:我|本人)(是|叫|住在|养了|在做)([^。！？!?，,；;、\n]{1,60})");
    private static final Pattern REMEMBER = Pattern.compile("(?:记住|别忘(?:了)?)[：:，,]?([^。！？!?，,；;、\n]{1,80})");
    private static final Pattern NAME = Pattern.compile("^(?:以后|请)?(?:叫我|我叫|主人叫)([^。！？!?，,；;、\n]{1,24})");
    private static final Pattern DATED = Pattern.compile("(?:下周|下星期)([一二三四五六日天])");
    private static final Pattern ISO_DATE = Pattern.compile("(?<![0-9])([0-9]{4}-[0-9]{2}-[0-9]{2})(?![0-9])");
    private static final Pattern SCHEDULED = Pattern.compile(
            "^我?((?:(?:下周|下星期)[一二三四五六日天]|[0-9]{4}-[0-9]{2}-[0-9]{2})\\s*(?:要|会|将|有)[^。！？!?，,；;、\n]{1,60})");

    private final PetMapper petMapper;
    private final PetMemoryMapper memoryMapper;
    private final PetWorldMemoryService worldMemoryService;
    private final LifeRuntimeService lifeRuntimeService;
    private final MemoryPolicy policy;
    private final MemorySources sources;

    public PetMemoryService(PetMapper petMapper, PetMemoryMapper memoryMapper,
                            PetWorldMemoryService worldMemoryService,
                            LifeRuntimeService lifeRuntimeService, MemoryPolicy policy, MemorySources sources) {
        this.petMapper = petMapper;
        this.memoryMapper = memoryMapper;
        this.worldMemoryService = worldMemoryService;
        this.lifeRuntimeService = lifeRuntimeService;
        this.policy = policy;
        this.sources = sources;
    }

    public List<PetMemoryVO> listMemories(long userId) {
        return page(userId, null, null, null, null, null, 100).items();
    }

    @Transactional(readOnly = true)
    public Page page(long userId, String tier, Boolean pinned, String status, String visibility, String cursor, int limit) {
        LocalDateTime now = policy.now();
        var query = byUser(userId);
        if (tier != null) query.eq(PetMemory::getTier, checked(tier, Set.of(CORE, LONG_TERM, RECENT)));
        if (Boolean.TRUE.equals(pinned)) query.isNotNull(PetMemory::getPinnedAt);
        if (Boolean.FALSE.equals(pinned)) query.isNull(PetMemory::getPinnedAt);
        if (visibility != null) query.eq(PetMemory::getVisibility, checked(visibility, Set.of("AI", "PRIVATE")));
        if (status != null) byStatus(query, checked(status, Set.of(ACTIVE, ARCHIVED, INVALID)), now);
        if (cursor != null) before(query, Cursor.decode(cursor));
        int size = Math.max(1, Math.min(100, limit));
        var rows = memoryMapper.selectList(ordered(query, size + 1));
        var items = rows.stream().limit(size).map(row -> view(row, now)).toList();
        return new Page(items, rows.size() > size ? Cursor.from(rows.get(size - 1)).encode() : null);
    }

    @Transactional(readOnly = true)
    public Summary summary(long userId) {
        LocalDateTime now = policy.now();
        return new Summary(memoryMapper.selectCount(byStatus(byUser(userId), ACTIVE, now)),
                memoryMapper.selectCount(byStatus(byUser(userId), ARCHIVED, now)),
                memoryMapper.selectCount(byStatus(byUser(userId), INVALID, now)),
                memoryMapper.selectCount(readable(userId, now)),
                memoryMapper.selectCount(byUser(userId).isNotNull(PetMemory::getPinnedAt)));
    }

    @Transactional
    public PetMemoryVO addUserMemory(long userId, MemoryCreateRequest request) {
        Pet pet = requirePet(userId, true);
        LocalDateTime now = policy.now();
        String type = normalizeType(request.type());
        String content = normalizeContent(request.content());
        String key = sha256("USER|" + type + "|" + normalizeForCompare(content));
        PetMemory previous = memoryMapper.selectOne(ordered(active(byUser(userId), now)
                .eq(PetMemory::getSource, "USER").eq(PetMemory::getType, type)
                .and(w -> w.eq(PetMemory::getDedupeKey, key).or().eq(PetMemory::getContent, content)), 1));
        if (previous != null) return view(previous, now);
        if (request.expiresAt() != null && !request.expiresAt().isAfter(now)) {
            throw ApiException.badRequest("保存期限必须晚于现在");
        }
        PetMemory row = create(pet, type, content, "USER", 3, "USER", findKey(userId, key) == null ? key : freshKey(), now);
        row.setExpiresAt(request.expiresAt());
        memoryMapper.insert(row);
        lifeRuntimeService.memoryAdded(userId);
        return view(row, now);
    }

    @Transactional
    public void deleteMemory(long userId, long memoryId) {
        remove(ownedForUpdate(userId, memoryId, null));
    }

    @Transactional
    public PetMemoryVO setAiReadable(long userId, long memoryId, boolean readable, Long version) {
        PetMemory memory = ownedForUpdate(userId, memoryId, version);
        LocalDateTime now = policy.now();
        String visibility = readable ? "AI" : "PRIVATE";
        if (!visibility.equals(memory.getVisibility())) {
            memory.setVisibility(visibility);
            update(memory, now);
            if (readable) lifeRuntimeService.memoryAdded(userId);
            else revokeDependencies(memory);
        }
        return view(memory, now);
    }

    @Transactional
    public PetMemoryVO correctMemory(long userId, long memoryId, String content, LocalDateTime validTo, Long version) {
        requirePet(userId, true);
        PetMemory memory = ownedForUpdate(userId, memoryId, version);
        LocalDateTime now = policy.now();
        assertUsable(memory, now);
        if (validTo != null && !validTo.isAfter(now)) throw ApiException.badRequest("事实截止时间必须晚于现在");
        String corrected = normalizeContent(content);
        if (CORE.equals(memory.getTier())) assertCoreBudget(userId, memoryId, corrected);
        memory.setContent(corrected);
        memory.setDedupeKey(freshKey());
        memory.setSource("USER");
        memory.setBaseTier(LONG_TERM);
        if (!CORE.equals(memory.getTier())) memory.setTier(LONG_TERM);
        memory.setExpiresAt(null);
        memory.setArchivedAt(null);
        memory.setValidTo(validTo);
        memory.setFactKey(factKey(corrected));
        supersede(memory, now, true);
        sources.revokeOrigins(userId, memoryId);
        worldMemoryService.markDeleted(userId, memoryId);
        update(memory, now);
        revokeDependencies(memory);
        return view(memory, now);
    }


    @Transactional
    public PetMemoryVO pin(long userId, long id, boolean pinned, long version) {
        var row = ownedForUpdate(userId, id, version);
        var now = policy.now();
        if (pinned == (row.getPinnedAt() != null)) return view(row, now);
        if (pinned) {
            assertUsable(row, now);
            row.setPinnedAt(now);
            row.setArchivedAt(null);
            if (!CORE.equals(row.getTier())) row.setTier(LONG_TERM);
        } else {
            row.setPinnedAt(null);
            if (!CORE.equals(row.getTier())) row.setTier(row.getBaseTier());
            if (archivedAt(row, now) != null && row.getArchivedAt() == null) row.setArchivedAt(now);
        }
        update(row, now);
        refreshContext(row, now);
        return view(row, now);
    }

    @Transactional
    public PetMemoryVO changeTier(long userId, long id, String tier, long version) {
        requirePet(userId, true);
        var row = ownedForUpdate(userId, id, version);
        var now = policy.now();
        if (CORE.equals(checked(tier, Set.of(CORE, "DEFAULT")))) {
            if (CORE.equals(row.getTier())) return view(row, now);
            assertUsable(row, now);
            if (archivedAt(row, now) != null) throw ApiException.conflict("请先恢复这条记忆");
            if (row.getFactKey() == null) row.setFactKey(factKey(row.getContent()));
            supersede(row, now, true);
            assertCoreBudget(userId, id, row.getContent());
            row.setTier(CORE);
        } else {
            if (!CORE.equals(row.getTier())) return view(row, now);
            row.setTier(row.getPinnedAt() != null ? LONG_TERM : row.getBaseTier());
            if (archivedAt(row, now) != null) row.setArchivedAt(now);
        }
        update(row, now);
        refreshContext(row, now);
        return view(row, now);
    }

    @Transactional
    public PetMemoryVO restore(long userId, long id, long version) {
        var row = ownedForUpdate(userId, id, version);
        var now = policy.now();
        assertUsable(row, now);
        if (archivedAt(row, now) == null) return view(row, now);
        row.setArchivedAt(null);
        row.setExpiresAt(policy.deadline(row, now));
        update(row, now);
        refreshContext(row, now);
        return view(row, now);
    }

    @Transactional
    public PetMemoryVO retention(long userId, long id, LocalDateTime expiresAt, long version) {
        var row = ownedForUpdate(userId, id, version);
        var now = policy.now();
        assertUsable(row, now);
        if (archivedAt(row, now) != null) throw ApiException.conflict("请先恢复这条记忆");
        if (expiresAt != null && !expiresAt.isAfter(now)) throw ApiException.badRequest("保存期限必须晚于现在");
        if (expiresAt == null && !"USER".equals(row.getSource()) && row.getPinnedAt() == null && !CORE.equals(row.getTier())) {
            throw ApiException.badRequest("请收藏这条记忆，或选择保存期限");
        }
        if (Objects.equals(row.getExpiresAt(), expiresAt)) return view(row, now);
        row.setExpiresAt(expiresAt == null ? policy.deadline(row, now) : expiresAt);
        update(row, now);
        refreshContext(row, now);
        return view(row, now);
    }

    /** Rules keep working without a model. The originating message has already been persisted. */
    @Transactional
    public void extractFromMessage(long userId, long messageId, String message) {
        if (message == null || message.isBlank()) return;
        String text = message.trim();
        if (text.endsWith("？") || text.endsWith("?") || text.length() > MAX_CONTENT) return;

        List<Candidate> candidates = new ArrayList<>();
        var name = NAME.matcher(text);
        if (name.find()) candidates.add(new Candidate("FACT", "主人叫" + name.group(1).trim(), 5));
        var scheduled = SCHEDULED.matcher(text);
        if (scheduled.find()) candidates.add(new Candidate("FACT", "主人" + scheduled.group(1), 4));
        addMatches(candidates, PREFERENCE, text, "PREFERENCE", 4, "主人", true);
        addMatches(candidates, WANT, text, "GOAL", 4, "主人", true);
        addMatches(candidates, GOAL, text, "GOAL", 4, "主人的目标是", false);
        addMatches(candidates, FACT, text, "FACT", 3, "主人", true);
        addMatches(candidates, REMEMBER, text, "FACT", 5, "主人提醒我：", false);
        if (candidates.isEmpty()) return;

        Pet pet = requirePet(userId, true);
        LocalDateTime now = policy.now();
        for (Candidate candidate : candidates.stream().distinct().limit(2).toList()) {
            String claim = sha256(candidate.type() + "|" + normalizeForCompare(candidate.content()));
            if (sources.origin(userId, "CHAT", messageId, claim) != null) continue;
            String ref = "CHAT:" + messageId;
            String key = sha256("CHAT|" + messageId + "|" + claim);
            PetMemory row = memoryMapper.selectOne(ordered(readable(userId, now)
                    .eq(PetMemory::getType, candidate.type())
                    .eq(PetMemory::getContent, candidate.content())
                    .likeRight(PetMemory::getSourceRef, "CHAT:")
                    .eq(PetMemory::getSource, "AI"), 1));
            if (row == null) {
                row = create(pet, candidate.type(), candidate.content(), "AI", candidate.importance(), ref, key, now);
                String factKey = row.getFactKey();
                if (factKey != null && protectedFactExists(userId, factKey, now)) continue;
                var date = factDeadline(candidate.content(), now.toLocalDate());
                if (date != null) {
                    row.setValidTo(date);
                    row.setExpiresAt(date);
                }
                supersede(row, now, false);
                memoryMapper.insert(row);
            }
            sources.link(userId, "CHAT", messageId, claim, row.getId());
        }
    }

    @Transactional
    public void recordAction(long userId, String action, long eventId) {
        String label = switch (action) {
            case "FEED" -> "主人今天喂了我，肚子饱饱的。";
            case "PET" -> "主人今天摸了摸我，我很开心。";
            case "PLAY" -> "主人今天陪我玩了一会儿。";
            default -> null;
        };
        if (label == null) return;
        Pet pet = requirePet(userId, true);
        if (sources.origin(userId, "EVENT", eventId, "ACTION") != null) return;
        var now = policy.now();
        String key = "ACTION:" + action + ":" + now.toLocalDate();
        var row = findKey(userId, key);
        if (row == null) {
            row = create(pet, "EVENT", label, "AI", 2, "ACTION:" + action, key, now);
            memoryMapper.insert(row);
        }
        sources.link(userId, "EVENT", eventId, "ACTION", row.getId());
        sources.linkActionMilestone(userId, eventId, action, row.getId());
    }

    @Transactional
    public Long recordSharedActivity(long userId, long activityId, long eventId, String kind,
                                     String title, String content, int importance) {
        Pet pet = requirePet(userId, true);
        var origin = sources.origin(userId, "EVENT", eventId, "SHARED");
        if (origin != null) return origin.revoked() ? null : origin.memoryId();
        var now = policy.now();
        String ref = kind + ":" + activityId;
        var row = create(pet, "EVENT", title + "：" + content, "AI", importance, ref, sha256(ref), now);
        row.setSharedActivity(true);
        row.setExpiresAt(policy.deadline(row, now));
        memoryMapper.insert(row);
        sources.link(userId, "EVENT", eventId, "SHARED", row.getId());
        return row.getId();
    }

    @Transactional(readOnly = true)
    public List<MemoryHit> core(long userId) {
        return memoryMapper.selectList(ordered(readable(userId, policy.now())
                        .eq(PetMemory::getTier, CORE), CORE_SIZE))
                .stream().map(row -> hit(row, 1)).toList();
    }

    @Transactional(readOnly = true)
    public List<MemoryHit> retrieve(long userId, String query, int limit) {
        int size = Math.max(0, Math.min(12, limit));
        String phrase = normalizeForCompare(query);
        if (size == 0 || phrase.isEmpty()) return List.of();
        LocalDateTime now = policy.now();
        Map<String, Integer> grams = bigrams(phrase);
        var longTerm = scan(userId, LONG_TERM, phrase, grams, now, size);
        var recent = scan(userId, RECENT, phrase, grams, now, size);
        int recentQuota = size / 3;
        int takeLong = Math.min(longTerm.size(), size - recentQuota);
        int takeRecent = Math.min(recent.size(), recentQuota);
        List<MemoryHit> hits = new ArrayList<>(longTerm.subList(0, takeLong));
        hits.addAll(recent.subList(0, takeRecent));
        var remaining = new ArrayList<>(longTerm.subList(takeLong, longTerm.size()));
        remaining.addAll(recent.subList(takeRecent, recent.size()));
        remaining.sort(RANK.reversed());
        hits.addAll(remaining.subList(0, Math.min(remaining.size(), size - hits.size())));
        hits.sort(RANK.reversed());
        return List.copyOf(hits);
    }

    private List<MemoryHit> scan(long userId, String tier, String phrase, Map<String, Integer> grams,
                                 LocalDateTime now, int limit) {
        PriorityQueue<MemoryHit> best = new PriorityQueue<>(RANK);
        Cursor cursor = null;
        List<PetMemory> rows;
        do {
            var query = readable(userId, now).eq(PetMemory::getTier, tier);
            if (cursor != null) before(query, cursor);
            rows = memoryMapper.selectList(ordered(query, SCAN_SIZE));
            for (var row : rows) {
                String content = normalizeForCompare(row.getContent()).replaceFirst("^主人(提醒我)?", "");
                boolean exact = phrase.length() >= 2 && (content.contains(phrase) || content.length() >= 2 && phrase.contains(content));
                double similarity = exact ? 1 : cosineBigram(grams, bigrams(content));
                if (similarity < .12) continue;
                double age = Math.max(0, ChronoUnit.MINUTES.between(row.getCreatedAt(), now) / 1440.0);
                double score = .68 * similarity + .14 * importance(row) / 5
                        + .1 * Math.exp(-age / 30) + (row.getPinnedAt() == null ? 0 : .08);
                best.add(hit(row, score));
                if (best.size() > limit) best.remove();
            }
            if (!rows.isEmpty()) cursor = Cursor.from(rows.get(rows.size() - 1));
        } while (rows.size() == SCAN_SIZE);
        return best.stream().sorted(RANK.reversed()).toList();
    }

    private static MemoryHit hit(PetMemory row, double score) {
        return new MemoryHit(row.getId(), row.getType(), row.getContent(), importance(row),
                row.getCreatedAt(), score, row.getTier(), version(row));
    }

    private PetMemory create(Pet pet, String type, String content, String source, int importance,
                             String sourceRef, String key, LocalDateTime now) {
        PetMemory row = new PetMemory();
        row.setPetId(pet.getId());
        row.setUserId(pet.getUserId());
        row.setType(type);
        row.setContent(normalizeContent(content));
        row.setSource(source);
        row.setVisibility("AI");
        row.setImportance(clamp(importance, 1, 5));
        row.setUseCount(0);
        row.setDedupeKey(key);
        row.setSourceRef(sourceRef);
        row.setCreatedAt(now);
        row.setUpdatedAt(now);
        row.setBaseTier(baseTier(type, source));
        row.setFactKey(factKey(content));
        if (row.getFactKey() != null) row.setBaseTier(LONG_TERM);
        row.setTier(row.getBaseTier());
        row.setExpiresAt(policy.deadline(row, now));
        row.setRowVersion(0L);
        return row;
    }

    private boolean protectedFactExists(long userId, String factKey, LocalDateTime now) {
        return memoryMapper.selectCount(active(byUser(userId), now).eq(PetMemory::getFactKey, factKey)
                .and(w -> w.eq(PetMemory::getTier, CORE).or().isNotNull(PetMemory::getPinnedAt)
                        .or().eq(PetMemory::getSource, "USER").or().eq(PetMemory::getVisibility, "PRIVATE"))) > 0;
    }

    private void supersede(PetMemory row, LocalDateTime now, boolean confirmed) {
        if (row.getFactKey() == null) return;
        var query = active(byUser(row.getUserId()), now).eq(PetMemory::getFactKey, row.getFactKey())
                .ne(row.getId() != null, PetMemory::getId, row.getId());
        if (!confirmed) query.eq(PetMemory::getVisibility, "AI").eq(PetMemory::getSource, "AI")
                .ne(PetMemory::getTier, CORE).isNull(PetMemory::getPinnedAt);
        for (var previous : memoryMapper.selectList(query.orderByAsc(PetMemory::getId).last("FOR UPDATE"))) {
            previous.setValidTo(now);
            update(previous, now);
            revokeDependencies(previous);
        }
    }

    private static String factKey(String content) {
        if (NAME.matcher(content).find()) return "preferred_name";
        if (content.startsWith("我住在") || content.startsWith("主人住在")) return "home_location";
        return null;
    }

    private static LocalDateTime factDeadline(String content, LocalDate today) {
        var absolute = ISO_DATE.matcher(content);
        if (absolute.find()) {
            try {
                var day = LocalDate.parse(absolute.group(1));
                return day.isBefore(today) ? null : day.plusDays(1).atStartOfDay();
            } catch (java.time.DateTimeException ignored) {
                return null;
            }
        }
        var relative = DATED.matcher(content);
        if (!relative.find()) return null;
        int weekday = "一二三四五六日天".indexOf(relative.group(1));
        var nextMonday = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY));
        return nextMonday.plusDays(Math.min(weekday, 6) + 1L).atStartOfDay();
    }

    private void assertCoreBudget(long userId, long excluded, String content) {
        var existing = memoryMapper.selectList(byUser(userId).eq(PetMemory::getTier, CORE)
                .ne(PetMemory::getId, excluded)
                .and(w -> w.isNull(PetMemory::getValidTo).or().gt(PetMemory::getValidTo, policy.now())));
        if (existing.size() >= CORE_SIZE || existing.stream().mapToInt(row -> row.getContent().length()).sum()
                + content.length() > CORE_CHARS) {
            throw ApiException.conflict("核心记忆最多 6 条，合计 600 字");
        }
    }

    private void assertUsable(PetMemory row, LocalDateTime now) {
        var archive = archivedAt(row, now);
        if (!valid(row, now) || archive != null && !archive.plusDays(policy.recoveryDays()).isAfter(now)) {
            throw ApiException.conflict("这条记忆已失效或超出恢复期限");
        }
    }

    private PetMemory ownedForUpdate(long userId, long id, Long expectedVersion) {
        var row = memoryMapper.selectOne(byUser(userId).eq(PetMemory::getId, id).last("FOR UPDATE"));
        if (row == null) throw ApiException.notFound("记忆不存在");
        if (expectedVersion != null && expectedVersion != version(row)) {
            throw ApiException.conflict("记忆已更新，请刷新后再试");
        }
        return row;
    }

    private void update(PetMemory row, LocalDateTime now) {
        row.setUpdatedAt(now);
        row.setRowVersion(version(row) + 1);
        memoryMapper.updateById(row);
    }

    private void remove(PetMemory row) {
        long userId = row.getUserId();
        long id = row.getId();
        sources.revokeOrigins(userId, id);
        sources.clearActivityReference(userId, id);
        worldMemoryService.markDeleted(userId, id);
        memoryMapper.deleteById(id);
        revokeDependencies(row);
    }

    List<PetMemory> due(LocalDateTime now, boolean purge) {
        var query = Wrappers.<PetMemory>lambdaQuery().isNull(PetMemory::getPinnedAt).ne(PetMemory::getTier, CORE);
        query.and(w -> w.isNull(PetMemory::getValidTo).or().gt(PetMemory::getValidTo, now));
        if (purge) query.le(PetMemory::getArchivedAt, now.minusDays(policy.recoveryDays()));
        else query.isNull(PetMemory::getArchivedAt).le(PetMemory::getExpiresAt, now);
        return memoryMapper.selectList(query.orderByAsc(PetMemory::getId).last("LIMIT 100"));
    }

    @Transactional
    public boolean maintain(long userId, long id, boolean purge) {
        var row = memoryMapper.selectOne(byUser(userId).eq(PetMemory::getId, id).last("FOR UPDATE"));
        if (row == null || row.getPinnedAt() != null || CORE.equals(row.getTier())) return false;
        var now = policy.now();
        if (!valid(row, now)) return false;
        if (purge) {
            if (row.getArchivedAt() == null || row.getArchivedAt().plusDays(policy.recoveryDays()).isAfter(now)) return false;
            remove(row);
        } else {
            var archive = archivedAt(row, now);
            if (row.getArchivedAt() != null || archive == null) return false;
            // 归档任务排队/停机可能导致迟到很久：从本次处理时间重新给恢复窗口，
            // 否则 archived_at 沿用旧的 expires_at，会一入库就被清理任务当成“已过恢复期”。
            LocalDateTime archivedAt = archive.isBefore(now.minusDays(policy.recoveryDays())) ? now : archive;
            row.setArchivedAt(archivedAt);
            update(row, now);
            revokeDependencies(row);
        }
        return true;
    }

    private void refreshContext(PetMemory row, LocalDateTime now) {
        if (valid(row, now) && archivedAt(row, now) == null && "AI".equals(row.getVisibility())) {
            lifeRuntimeService.memoryAdded(row.getUserId());
        } else revokeDependencies(row);
    }

    private void revokeDependencies(PetMemory row) {
        long userId = row.getUserId();
        lifeRuntimeService.memoryDeleted(userId, row.getId());
        for (long eventId : sources.eventIds(userId, row.getId())) {
            lifeRuntimeService.sourceRevoked(userId, "EVENT", eventId);
        }
        for (long messageId : sources.originIds(userId, row.getId(), "CHAT")) {
            lifeRuntimeService.sourceRevoked(userId, "CHAT", messageId);
        }
    }

    private PetMemoryVO view(PetMemory row, LocalDateTime now) {
        var archive = archivedAt(row, now);
        return new PetMemoryVO(row.getId(), row.getType(), row.getContent(), row.getSource(), row.getVisibility(),
                importance(row), row.getSourceRef(), row.getCreatedAt(), row.getTier(), row.getPinnedAt(),
                row.getExpiresAt(), archive, archive == null ? null : archive.plusDays(policy.recoveryDays()),
                row.getValidTo(), !valid(row, now) ? INVALID : archive == null ? ACTIVE : ARCHIVED, version(row));
    }

    private static int importance(PetMemory row) {
        return row.getImportance() == null ? 3 : clamp(row.getImportance(), 1, 5);
    }

    private static long version(PetMemory row) { return row.getRowVersion() == null ? 0 : row.getRowVersion(); }

    private static String freshKey() { return sha256(UUID.randomUUID().toString()); }

    private PetMemory findKey(long userId, String key) {
        return memoryMapper.selectOne(byUser(userId).eq(PetMemory::getDedupeKey, key));
    }

    private static LambdaQueryWrapper<PetMemory> byUser(long userId) {
        return Wrappers.<PetMemory>lambdaQuery().eq(PetMemory::getUserId, userId);
    }

    private static LambdaQueryWrapper<PetMemory> readable(long userId, LocalDateTime now) {
        return active(byUser(userId).eq(PetMemory::getVisibility, "AI"), now);
    }

    private static LambdaQueryWrapper<PetMemory> byStatus(LambdaQueryWrapper<PetMemory> query,
                                                           String status, LocalDateTime now) {
        return switch (status) {
            case ACTIVE -> active(query, now);
            case INVALID -> query.le(PetMemory::getValidTo, now);
            case ARCHIVED -> query.and(w -> w.isNull(PetMemory::getValidTo).or().gt(PetMemory::getValidTo, now))
                    .and(w -> w.isNotNull(PetMemory::getArchivedAt).or(expiry -> expiry
                            .isNull(PetMemory::getPinnedAt).ne(PetMemory::getTier, CORE).le(PetMemory::getExpiresAt, now)));
            default -> throw ApiException.badRequest("未知记忆状态");
        };
    }

    private static LambdaQueryWrapper<PetMemory> ordered(LambdaQueryWrapper<PetMemory> query, int size) {
        return query.orderByDesc(PetMemory::getCreatedAt, PetMemory::getId).last("LIMIT " + size);
    }

    private static void before(LambdaQueryWrapper<PetMemory> query, Cursor cursor) {
        query.and(w -> w.lt(PetMemory::getCreatedAt, cursor.createdAt()).or(same ->
                same.eq(PetMemory::getCreatedAt, cursor.createdAt()).lt(PetMemory::getId, cursor.id())));
    }

    private static String checked(String value, Set<String> allowed) {
        if (!allowed.contains(value)) throw ApiException.badRequest("未知记忆筛选项");
        return value;
    }

    private record Cursor(LocalDateTime createdAt, long id) {
        static Cursor from(PetMemory row) { return new Cursor(row.getCreatedAt(), row.getId()); }

        String encode() {
            return Base64.getUrlEncoder().withoutPadding().encodeToString((createdAt + "|" + id).getBytes(StandardCharsets.UTF_8));
        }

        static Cursor decode(String token) {
            try {
                if (token.length() > 100) throw new IllegalArgumentException();
                String[] parts = new String(Base64.getUrlDecoder().decode(token), StandardCharsets.UTF_8).split("\\|", -1);
                if (parts.length != 2) throw new IllegalArgumentException();
                return new Cursor(LocalDateTime.parse(parts[0]), Long.parseLong(parts[1]));
            } catch (RuntimeException invalid) {
                throw ApiException.badRequest("分页游标无效");
            }
        }
    }

    private void addMatches(List<Candidate> candidates, Pattern pattern, String text,
                            String type, int importance, String prefix, boolean withVerb) {
        Matcher matcher = pattern.matcher(text);
        while (matcher.find() && candidates.size() < 4) {
            String object = matcher.group(matcher.groupCount()).trim();
            if (object.isBlank() || object.contains("什么") || object.contains("吗")) {
                continue;
            }
            String verb = withVerb && matcher.groupCount() >= 2 ? matcher.group(1) : "";
            String content = prefix + verb + object;
            candidates.add(new Candidate(type, content, importance));
        }
    }

    private String normalizeContent(String content) {
        if (content == null) {
            throw ApiException.badRequest("记忆内容不能为空");
        }
        String text = content.trim();
        if (text.isEmpty()) {
            throw ApiException.badRequest("记忆内容不能为空");
        }
        if (text.length() > MAX_CONTENT) {
            text = text.substring(0, MAX_CONTENT);
        }
        return text;
    }

    private String normalizeType(String type) {
        String value = type == null || type.isBlank() ? "FACT" : type.toUpperCase(Locale.ROOT);
        return TYPES.contains(value) ? value : "FACT";
    }

    private Pet requirePet(long userId, boolean lock) {
        Pet pet = petMapper.selectOne(Wrappers.<Pet>lambdaQuery().eq(Pet::getUserId, userId).last(lock, "FOR UPDATE"));
        if (pet == null) {
            throw ApiException.notFound("宠物不存在");
        }
        return pet;
    }

    private static String normalizeForCompare(String text) {
        return text == null ? "" : text.replaceAll("[\\s\\p{Punct}，。！？、；：“”‘’（）【】《》…—·]", "")
                .toLowerCase(Locale.ROOT);
    }

    private static String sha256(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder(bytes.length * 2);
            for (byte value : bytes) {
                builder.append(String.format("%02x", value));
            }
            return builder.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }

    private static double cosineBigram(Map<String, Integer> bigramsA, Map<String, Integer> bigramsB) {
        double dot = 0;
        double normA = 0;
        double normB = 0;
        for (Map.Entry<String, Integer> entry : bigramsA.entrySet()) {
            int countA = entry.getValue();
            normA += countA * countA;
            Integer countB = bigramsB.get(entry.getKey());
            if (countB != null) {
                dot += countA * countB;
            }
        }
        for (int count : bigramsB.values()) {
            normB += count * count;
        }
        if (normA == 0 || normB == 0) {
            return 0;
        }
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }

    private static Map<String, Integer> bigrams(String text) {
        Map<String, Integer> map = new HashMap<>();
        if (text.length() < 2) {
            map.put(text, 1);
            return map;
        }
        for (int i = 0; i < text.length() - 1; i++) {
            map.merge(text.substring(i, i + 2), 1, Integer::sum);
        }
        return map;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private record Candidate(String type, String content, int importance) {
    }
}

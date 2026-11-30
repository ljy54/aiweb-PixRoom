package com.pixroom.pet;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.pixroom.pet.entity.PetMemory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

@Component
public record MemoryPolicy(Clock clock,
                           @Value("${pixroom.memory.recent-days:5}") int recentDays,
                           @Value("${pixroom.memory.shared-days:14}") int sharedDays,
                           @Value("${pixroom.memory.long-term-days:30}") int longTermDays,
                           @Value("${pixroom.memory.recovery-days:7}") int recoveryDays) {
    public static final String CORE = "CORE";
    public static final String LONG_TERM = "LONG_TERM";
    public static final String RECENT = "RECENT";
    public static final String ACTIVE = "ACTIVE";
    public static final String ARCHIVED = "ARCHIVED";
    public static final String INVALID = "INVALID";

    public MemoryPolicy {
        if (recentDays <= 0 || sharedDays <= 0 || longTermDays <= 0 || recoveryDays <= 0) {
            throw new IllegalArgumentException("记忆期限必须为正数");
        }
    }

    public LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneId.of("Asia/Shanghai")).truncatedTo(ChronoUnit.MILLIS);
    }

    public static String baseTier(String type, String source) {
        return "USER".equals(source) || "GOAL".equals(type) || "PREFERENCE".equals(type) ? LONG_TERM : RECENT;
    }

    public LocalDateTime deadline(PetMemory row, LocalDateTime from) {
        if ("USER".equals(row.getSource())) return null;
        if (LONG_TERM.equals(row.getBaseTier())) return from.plusDays(longTermDays);
        return from.plusDays(Boolean.TRUE.equals(row.getSharedActivity()) ? sharedDays : recentDays);
    }

    public static boolean valid(PetMemory row, LocalDateTime now) {
        return row.getValidTo() == null || row.getValidTo().isAfter(now);
    }

    public static LocalDateTime archivedAt(PetMemory row, LocalDateTime now) {
        if (row.getArchivedAt() != null) return row.getArchivedAt();
        LocalDateTime expiry = row.getExpiresAt();
        return row.getPinnedAt() == null && !CORE.equals(row.getTier()) && expiry != null && !expiry.isAfter(now)
                ? expiry : null;
    }

    public static LambdaQueryWrapper<PetMemory> active(LambdaQueryWrapper<PetMemory> query, LocalDateTime now) {
        return query.and(w -> w.isNull(PetMemory::getValidTo).or().gt(PetMemory::getValidTo, now))
                .isNull(PetMemory::getArchivedAt)
                .and(w -> w.isNull(PetMemory::getExpiresAt).or().gt(PetMemory::getExpiresAt, now)
                        .or().isNotNull(PetMemory::getPinnedAt).or().eq(PetMemory::getTier, CORE));
    }

    public static String readableSql(String alias) {
        return alias + ".visibility='AI' AND (" + alias + ".valid_to IS NULL OR " + alias + ".valid_to>?) AND "
                + alias + ".archived_at IS NULL AND (" + alias + ".expires_at IS NULL OR " + alias + ".expires_at>? OR "
                + alias + ".pinned_at IS NOT NULL OR " + alias + ".tier='CORE')";
    }
}

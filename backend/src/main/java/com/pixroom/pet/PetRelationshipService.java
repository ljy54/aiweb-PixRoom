package com.pixroom.pet;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.pixroom.pet.entity.PetRelationship;
import com.pixroom.pet.mapper.PetRelationshipMapper;
import com.pixroom.pet.vo.PetRelationshipVO;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/**
 * 宠物与主人的关系状态：亲密度、信任、想念、好奇。
 * 这些值会进入聊天提示词，让回复体现“关系在变化”，而不是每次从零开始。
 */
@Service
public class PetRelationshipService {

    private final PetRelationshipMapper mapper;

    public PetRelationshipService(PetRelationshipMapper mapper) {
        this.mapper = mapper;
    }

    @Transactional
    public PetRelationshipVO enterChat(long userId) {
        PetRelationship row = getOrCreate(userId);
        PetRelationshipVO snapshot = toVO(row);
        row.setAffinity(clamp(value(row.getAffinity()) + 1));
        row.setChatCount(value(row.getChatCount()) + 1);
        row.setLastChatAt(LocalDateTime.now());
        row.setLastSeenAt(LocalDateTime.now());
        row.setMissing(0);
        row.setUpdatedAt(LocalDateTime.now());
        mapper.updateById(row);
        return snapshot;
    }

    @Transactional
    public void touchAction(long userId, String action) {
        PetRelationship row = getOrCreate(userId);
        int affinityGain = "PLAY".equals(action) ? 3 : "FEED".equals(action) ? 2 : 1;
        row.setAffinity(clamp(value(row.getAffinity()) + affinityGain));
        row.setTrust(clamp(value(row.getTrust()) + 1));
        row.setLastSeenAt(LocalDateTime.now());
        row.setMissing(0);
        row.setUpdatedAt(LocalDateTime.now());
        mapper.updateById(row);
    }

    @Transactional
    public PetRelationshipVO snapshot(long userId) {
        return toVO(getOrCreate(userId));
    }

    /**
     * 每日问候只放行一次：条件更新避免两个标签页同时插入。
     * 返回 true 表示今天第一次，false 表示已经问候过。
     */
    @Transactional
    public boolean markGreetedToday(long userId) {
        getOrCreate(userId);
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime todayStart = LocalDate.now(ZoneId.of("Asia/Shanghai")).atStartOfDay();
        int updated = mapper.update(null, Wrappers.<PetRelationship>lambdaUpdate()
                .eq(PetRelationship::getUserId, userId)
                .and(wrapper -> wrapper.isNull(PetRelationship::getLastGreetedAt)
                        .or().lt(PetRelationship::getLastGreetedAt, todayStart))
                .set(PetRelationship::getLastGreetedAt, now)
                .set(PetRelationship::getLastSeenAt, now)
                .set(PetRelationship::getUpdatedAt, now));
        return updated > 0;
    }

    private PetRelationship getOrCreate(long userId) {
        PetRelationship row = mapper.selectById(userId);
        if (row != null) {
            return row;
        }
        LocalDateTime now = LocalDateTime.now();
        row = new PetRelationship();
        row.setUserId(userId);
        row.setAffinity(10);
        row.setTrust(5);
        row.setMissing(0);
        row.setBoredom(0);
        row.setCuriosity(60);
        row.setChatCount(0);
        row.setCreatedAt(now);
        row.setUpdatedAt(now);
        mapper.insert(row);
        return row;
    }

    private PetRelationshipVO toVO(PetRelationship row) {
        long hours = 0;
        if (row.getLastSeenAt() != null) {
            hours = Math.max(0, ChronoUnit.MINUTES.between(row.getLastSeenAt(), LocalDateTime.now()) / 60);
        }
        int missing = clamp((int) Math.min(100, hours * 3));
        if (row.getMissing() != null && row.getMissing() > missing) {
            missing = row.getMissing();
        }
        return new PetRelationshipVO(
                value(row.getAffinity()),
                value(row.getTrust()),
                missing,
                value(row.getBoredom()),
                value(row.getCuriosity()),
                hours,
                value(row.getChatCount()));
    }

    private static int value(Integer number) {
        return number == null ? 0 : number;
    }

    private static int clamp(int value) {
        return Math.max(0, Math.min(100, value));
    }
}

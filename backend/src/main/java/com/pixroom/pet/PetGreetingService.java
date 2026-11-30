package com.pixroom.pet;

import com.pixroom.pet.entity.Pet;
import com.pixroom.pet.entity.PetLifeEvent;
import com.pixroom.pet.vo.PetGreetingVO;
import com.pixroom.pet.vo.PetRelationshipVO;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * 每日第一次进房间的问候：用昨天真实发生的小事，或“多久没见”兜底。
 * 一天只展示一次；没有模型时也成立，因此不调用 AI。
 */
@Service
public class PetGreetingService {

    private final PetService petService;
    private final PetLifeService lifeService;
    private final PetRelationshipService relationshipService;
    private final MemorySources sources;
    private final MemoryPolicy policy;

    public PetGreetingService(PetService petService, PetLifeService lifeService,
                              PetRelationshipService relationshipService, MemorySources sources, MemoryPolicy policy) {
        this.petService = petService;
        this.lifeService = lifeService;
        this.relationshipService = relationshipService;
        this.sources = sources;
        this.policy = policy;
    }

    public PetGreetingVO greet(long userId) {
        Pet pet = petService.requireOwned(userId);
        PetRelationshipVO before = relationshipService.snapshot(userId);
        String line = buildLine(userId, pet, before);
        boolean shown = relationshipService.markGreetedToday(userId);
        if (!shown) {
            return new PetGreetingVO(null, false);
        }
        return new PetGreetingVO(line, true);
    }

    private String buildLine(long userId, Pet pet, PetRelationshipVO relationship) {
        LocalDate yesterday = policy.now().toLocalDate().minusDays(1);
        List<PetLifeEvent> recent = lifeService.recentEntities(userId, 16);
        var allowed = sources.allowedEvents(userId, recent.stream().map(PetLifeEvent::getId).toList());
        Optional<PetLifeEvent> yesterdayEvent = recent.stream()
                .filter(event -> allowed.contains(event.getId()) && event.getOccurredAt() != null
                        && event.getOccurredAt().toLocalDate().equals(yesterday))
                .findFirst();
        if (yesterdayEvent.isPresent()) {
            return lineFor(yesterdayEvent.get());
        }
        if (relationship != null && relationship.hoursSinceSeen() >= 6) {
            return "主人回来啦，我刚刚还在窗边等你。";
        }
        return "我是" + pet.getName() + "，今天也一起待着吧。";
    }

    private String lineFor(PetLifeEvent event) {
        return switch (event.getEventType() == null ? "" : event.getEventType()) {
            case "FEED" -> "昨天你喂我的时候，我到现在还记得。";
            case "PET" -> "昨天你摸我头，我偷偷蹭了你一下。";
            case "PLAY" -> "昨天的小球还滚在角落里，今天再玩一次吗？";
            case "EXPLORE" -> "昨天" + event.getTitle() + "，我记着呢。";
            case "ROOM_EDIT" -> "房间换了新样子，我昨天绕了好几圈。";
            case "CHAT" -> "昨天你说的话，我还在想。";
            case "MILESTONE" -> "昨天是" + event.getTitle() + "，我记着呢。";
            default -> "昨天的事，我还记得一点。";
        };
    }
}

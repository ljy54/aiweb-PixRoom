package com.pixroom.ai;

import com.pixroom.pet.vo.PetVO;
import org.junit.jupiter.api.Test;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class OfflineWorldReplyTest {
    @Test
    void unavailableModelStillAnswersWithTheRealOutdoorActivity() {
        PetVO pet = new PetVO(1L, "小鲸", "WHALE", Map.of(), 1, 0, 100,
                80, 70, 20, LocalDateTime.now());
        String reply = new OfflineReplyService().reply(pet, List.of(), "你在哪里", "我现在在海边看海浪。");
        assertTrue(reply.startsWith("我现在在海边看海浪。"));
        assertFalse(reply.contains("房间还空空的"));
    }
}

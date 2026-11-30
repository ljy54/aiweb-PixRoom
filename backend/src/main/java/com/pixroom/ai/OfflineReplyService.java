package com.pixroom.ai;

import com.pixroom.pet.vo.PetVO;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 未配置模型时的本地规则回复：根据宠物状态、房间物件、时间生成 3-5 句短句。
 * UI 会标注“离线陪伴模式”，不冒充大模型。
 */
@Component
public class OfflineReplyService {

    private final Random random = new Random();

    public String reply(PetVO pet, List<String> roomComponentNames, String userMessage) {
        return reply(pet, roomComponentNames, userMessage, "");
    }

    public String reply(PetVO pet, List<String> roomComponentNames, String userMessage, String worldLine) {
        List<String> lines = new ArrayList<>();
        boolean inWorld = worldLine != null && !worldLine.isBlank();
        if (inWorld) lines.add(worldLine);
        String name = pet.name();
        int hour = LocalDateTime.now().getHour();
        String timeWord = hour < 6 ? "这么晚还不睡呀" : hour < 12 ? "早上好" : hour < 18 ? "下午好" : "晚上好";

        if (pet.hunger() > 65) {
            lines.add(name + "的肚子咕咕叫了，能不能先喂我一点东西？");
        } else if (pet.energy() < 30) {
            lines.add(name + "有点困了，想靠在你身边打个盹。");
        } else if (pet.mood() < 35) {
            lines.add(name + "今天有点没精神，陪我玩一会儿好不好？");
        } else if (!inWorld) {
            lines.add(timeWord + "，我一直在等你回来。");
        }

        if (inWorld) {
            lines.add("今天的小事，我会慢慢讲给你听。");
        } else if (roomComponentNames != null && !roomComponentNames.isEmpty()) {
            String item = roomComponentNames.get(random.nextInt(roomComponentNames.size()));
            lines.add("房间里的「" + item + "」让我觉得很安心。");
        } else {
            lines.add("房间还空空的，我们添一点喜欢的东西吧。");
        }

        if (userMessage != null && !userMessage.isBlank()) {
            lines.add("你说的“" + ellipsis(userMessage, 18) + "”，我记在小本子里啦。");
        }
        lines.add("（离线陪伴模式：配置模型 Key 后，我就能用大模型和你聊天了。）");
        return String.join("\n", lines);
    }

    private String ellipsis(String text, int max) {
        String cleaned = text.replaceAll("\\s+", " ").trim();
        return cleaned.length() <= max ? cleaned : cleaned.substring(0, max) + "…";
    }
}

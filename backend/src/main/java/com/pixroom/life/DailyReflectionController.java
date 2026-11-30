package com.pixroom.life;
import com.pixroom.common.api.Result;
import org.springframework.web.bind.annotation.*;
import java.util.List;
@RestController
public class DailyReflectionController {
    private final DailyReflectionStore store;
    public DailyReflectionController(DailyReflectionStore store) { this.store=store; }
    @GetMapping("/api/pet/reflections")
    public Result<List<DailyReflectionStore.Review>> recent(@RequestAttribute("userId") Long userId) {
        return Result.ok(store.recent(userId));
    }
}

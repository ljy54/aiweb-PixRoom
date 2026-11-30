package com.pixroom.pet;

import com.pixroom.common.api.Result;
import com.pixroom.pet.vo.PetMemoryVO;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDateTime;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/pet/memories")
public class MemoryPermissionController {
    private final PetMemoryService memories;
    public MemoryPermissionController(PetMemoryService memories) { this.memories = memories; }
    public record Permission(@NotNull Boolean aiReadable, Long expectedVersion) {}
    public record Correction(@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max=500) String content,
                             LocalDateTime validTo, Long expectedVersion) {}
    public record Pin(@NotNull Boolean pinned, @NotNull Long expectedVersion) {}
    public record Tier(@NotNull String tier, @NotNull Long expectedVersion) {}
    public record Version(@NotNull Long expectedVersion) {}
    public record Retention(LocalDateTime expiresAt, @NotNull Long expectedVersion) {}

    @GetMapping("/page")
    public Result<PetMemoryService.Page> page(@RequestAttribute("userId") Long userId,
            @RequestParam(required = false) String tier, @RequestParam(required = false) Boolean pinned,
            @RequestParam(required = false) String status, @RequestParam(required = false) String visibility,
            @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "30") int limit) {
        return Result.ok(memories.page(userId, tier, pinned, status, visibility, cursor, limit));
    }

    @GetMapping("/summary")
    public Result<PetMemoryService.Summary> summary(@RequestAttribute("userId") Long userId) {
        return Result.ok(memories.summary(userId));
    }

    @PatchMapping("/{id}/pin")
    public Result<PetMemoryVO> pin(@RequestAttribute("userId") Long userId, @PathVariable Long id,
                                   @Valid @RequestBody Pin request) {
        return Result.ok(memories.pin(userId, id, request.pinned(), request.expectedVersion()));
    }

    @PatchMapping("/{id}/tier")
    public Result<PetMemoryVO> tier(@RequestAttribute("userId") Long userId, @PathVariable Long id,
                                    @Valid @RequestBody Tier request) {
        return Result.ok(memories.changeTier(userId, id, request.tier(), request.expectedVersion()));
    }

    @PostMapping("/{id}/restore")
    public Result<PetMemoryVO> restore(@RequestAttribute("userId") Long userId, @PathVariable Long id,
                                       @Valid @RequestBody Version request) {
        return Result.ok(memories.restore(userId, id, request.expectedVersion()));
    }

    @PatchMapping("/{id}/retention")
    public Result<PetMemoryVO> retention(@RequestAttribute("userId") Long userId, @PathVariable Long id,
                                         @Valid @RequestBody Retention request) {
        return Result.ok(memories.retention(userId, id, request.expiresAt(), request.expectedVersion()));
    }
    @PatchMapping("/{id}/content")
    public Result<PetMemoryVO> correct(@RequestAttribute("userId") Long userId,
            @PathVariable Long id, @Valid @RequestBody Correction request) {
        return Result.ok(memories.correctMemory(userId, id, request.content(), request.validTo(), request.expectedVersion()));
    }
    @PatchMapping("/{id}/permission")
    public Result<PetMemoryVO> update(@RequestAttribute("userId") Long userId,
            @PathVariable Long id, @Valid @RequestBody Permission request) {
        return Result.ok(memories.setAiReadable(userId, id, request.aiReadable(), request.expectedVersion()));
    }
}

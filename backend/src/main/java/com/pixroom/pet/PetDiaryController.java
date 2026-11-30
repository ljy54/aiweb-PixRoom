package com.pixroom.pet;

import com.pixroom.common.api.Result;
import com.pixroom.pet.dto.DiaryCreateRequest;
import com.pixroom.pet.vo.DiaryVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping({"/api/pet/diary", "/api/pet/diaries"})
public class PetDiaryController {

    private final PetDiaryService diaryService;

    public PetDiaryController(PetDiaryService diaryService) {
        this.diaryService = diaryService;
    }

    @GetMapping
    public Result<List<DiaryVO>> list(@RequestAttribute("userId") Long userId,
                                      @RequestParam(defaultValue = "30") int limit) {
        return Result.ok(diaryService.list(userId, limit));
    }

    @PostMapping
    public Result<DiaryVO> create(@RequestAttribute("userId") Long userId,
                                  @Valid @RequestBody DiaryCreateRequest request) {
        return Result.ok(diaryService.create(userId, request));
    }

    @PutMapping("/{id}")
    public Result<DiaryVO> updateDraft(@RequestAttribute("userId") Long userId, @PathVariable long id,
                                      @Valid @RequestBody DiaryCreateRequest request) {
        return Result.ok(diaryService.updateDraft(userId, id, request));
    }

    /** 草稿转正；POST 与 PATCH 都接受，路径兼容 /pet/diary 与 /pet/diaries。 */
    @PostMapping("/{id}/publish")
    public Result<DiaryVO> publish(@RequestAttribute("userId") Long userId, @PathVariable long id) {
        return Result.ok(diaryService.publish(userId, id));
    }

    @PatchMapping("/{id}/publish")
    public Result<DiaryVO> publishPatch(@RequestAttribute("userId") Long userId, @PathVariable long id) {
        return Result.ok(diaryService.publish(userId, id));
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@RequestAttribute("userId") Long userId, @PathVariable("id") Long id) {
        diaryService.delete(userId, id);
        return Result.ok();
    }
}

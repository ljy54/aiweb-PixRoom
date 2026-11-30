package com.pixroom.pet;

import com.pixroom.common.api.Result;
import com.pixroom.pet.dto.InteractionLineRequest;
import com.pixroom.pet.dto.LifeExploreRequest;
import com.pixroom.pet.dto.MemoryCreateRequest;
import com.pixroom.pet.dto.PetActionRequest;
import com.pixroom.pet.dto.PetUpdateRequest;
import com.pixroom.pet.vo.InteractionLineVO;
import com.pixroom.pet.vo.PetActionVO;
import com.pixroom.pet.vo.PetGreetingVO;
import com.pixroom.pet.vo.PetLifeEventVO;
import com.pixroom.pet.vo.PetMemoryVO;
import com.pixroom.pet.vo.PetVO;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PutMapping;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/pet")
public class PetController {

    private final PetService petService;
    private final PetInteractionService interactionService;
    private final PetLifeService lifeService;
    private final PetGreetingService greetingService;

    public PetController(PetService petService, PetInteractionService interactionService,
                         PetLifeService lifeService, PetGreetingService greetingService) {
        this.petService = petService;
        this.interactionService = interactionService;
        this.lifeService = lifeService;
        this.greetingService = greetingService;
    }

    @GetMapping
    public Result<PetVO> get(@RequestAttribute("userId") Long userId) {
        return Result.ok(petService.getOwned(userId));
    }

    public record FormRequest(String form) {}
    public record PersonaResponse(PetPersona persona, String version) {}
    @org.springframework.beans.factory.annotation.Autowired private com.pixroom.life.PersonaProvider personaProvider;

    @PutMapping("/form")
    public Result<PetVO> form(@RequestAttribute("userId") Long userId, @RequestBody FormRequest request) {
        return Result.ok(petService.setForm(userId, request.form()));
    }
    @GetMapping("/persona")
    public Result<PersonaResponse> persona(@RequestAttribute("userId") Long userId) {
        return Result.ok(new PersonaResponse(petService.persona(petService.requireOwned(userId)), personaProvider.version(userId)));
    }
    @PutMapping("/persona")
    public Result<PersonaResponse> persona(@RequestAttribute("userId") Long userId, @RequestBody(required=false) PetPersona request) {
        PetPersona saved = petService.setPersona(userId, request);
        return Result.ok(new PersonaResponse(saved, personaProvider.version(userId)));
    }

    @PatchMapping
    public Result<PetVO> update(@RequestAttribute("userId") Long userId,
                                @Valid @RequestBody PetUpdateRequest request) {
        return Result.ok(petService.update(userId, request));
    }

    @PostMapping("/actions")
    public Result<PetActionVO> act(@RequestAttribute("userId") Long userId,
                                   @Valid @RequestBody PetActionRequest request) {
        return Result.ok(petService.act(userId, request));
    }

    @GetMapping("/memories")
    public Result<List<PetMemoryVO>> memories(@RequestAttribute("userId") Long userId) {
        return Result.ok(petService.listMemories(userId));
    }

    @PostMapping("/memories")
    public Result<PetMemoryVO> addMemory(@RequestAttribute("userId") Long userId,
                                         @Valid @RequestBody MemoryCreateRequest request) {
        return Result.ok(petService.addMemory(userId, request));
    }

    @DeleteMapping("/memories/{id}")
    public Result<Void> deleteMemory(@RequestAttribute("userId") Long userId, @PathVariable("id") Long id) {
        petService.deleteMemory(userId, id);
        return Result.ok();
    }

    @GetMapping("/life")
    public Result<List<PetLifeEventVO>> life(@RequestAttribute("userId") Long userId,
                                             @RequestParam(value = "date", required = false)
                                             @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return Result.ok(lifeService.byDate(userId, date));
    }

    @GetMapping("/life/recent")
    public Result<List<PetLifeEventVO>> recentLife(@RequestAttribute("userId") Long userId,
                                                   @RequestParam(value = "limit", defaultValue = "20") int limit) {
        return Result.ok(lifeService.recent(userId, limit));
    }

    /** 客户端上报“走到某个物件旁边看了看”；只记事实，不发奖励。 */
    @PostMapping("/life/explore")
    public Result<PetLifeEventVO> explore(@RequestAttribute("userId") Long userId,
                                          @Valid @RequestBody LifeExploreRequest request) {
        return Result.ok(lifeService.recordExplore(userId, request.componentId()));
    }

    /** 每日首次进入房间的问候；重复调用返回 shown=false。 */
    @PostMapping("/greeting")
    public Result<PetGreetingVO> greeting(@RequestAttribute("userId") Long userId) {
        return Result.ok(greetingService.greet(userId));
    }

    /** 首次遇到组件时生成专属台词；失败返回 null，前端回退模板。 */
    @PostMapping("/interaction-line")
    public Result<InteractionLineVO> interactionLine(@RequestAttribute("userId") Long userId,
                                                      @Valid @RequestBody InteractionLineRequest request) {
        return Result.ok(interactionService.getOrGenerate(userId, request));
    }
}

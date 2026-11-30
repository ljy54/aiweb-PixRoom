package com.pixroom.world;

import com.pixroom.common.api.Result;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;

/** Authentication is supplied by the existing HttpOnly-cookie AuthInterceptor. */
@RestController
@RequestMapping("/api/world")
public class WorldController {
    private final WorldService world;
    public WorldController(WorldService world){this.world=world;}
    public record SceneRequest(@NotBlank String scene){}
    public record MoveRequest(@NotNull Integer x,@NotNull Integer y){}
    public record ActivityRequest(@NotBlank String type, Long componentId){}
    public record SettingsRequest(@NotNull Boolean decorationsEnabled){}
    public record PlacementRequest(@NotBlank String template,@NotNull Integer x,@NotNull Integer y,@NotNull @Min(1) Long version){}
    public record PlacementMoveRequest(@NotNull Integer x,@NotNull Integer y,@NotNull @Min(1) Long version){}
    public record VersionRequest(@NotNull @Min(1) Long version){}
    public record ProposalRequest(@NotBlank String template){}
    public record RelocateRequest(@NotNull Integer x,@NotNull Integer y,@NotNull @Min(1) Integer revision){}
    public record ResponseRequest(@NotBlank String decision,@NotNull @Min(1) Integer revision){}
    @GetMapping public Result<WorldSnapshot> get(@RequestAttribute("userId") Long user){return Result.ok(world.get(user));}
    /** 独立环境/天气接口（也可从世界快照的 environment 字段读取，两者同一时刻一致）。 */
    @GetMapping("/environment") public Result<WorldEnvironment> environment(@RequestAttribute("userId") Long user){return Result.ok(world.environment(user));}
    public record EnvironmentRequest(@Size(max=16) String weather,@Size(max=16) String phase,Boolean reset){}
    @PutMapping("/environment") public Result<WorldSnapshot> setEnvironment(@RequestAttribute("userId") Long user,@Valid @RequestBody EnvironmentRequest request){
        return Result.ok(world.setEnvironment(user,request.weather(),request.phase(),Boolean.TRUE.equals(request.reset())));
    }
    @PostMapping("/reconcile") public Result<WorldSnapshot> reconcile(@RequestAttribute("userId") Long user){return Result.ok(world.reconcile(user));}
    @PostMapping("/travel") public Result<WorldSnapshot> travel(@RequestAttribute("userId") Long user,@Valid @RequestBody SceneRequest r){return Result.ok(world.travel(user,r.scene));}
    @PostMapping("/move") public Result<WorldSnapshot> move(@RequestAttribute("userId") Long user,@Valid @RequestBody MoveRequest r){return Result.ok(world.move(user,r.x,r.y));}
    @PostMapping("/poke") public Result<WorldSnapshot> poke(@RequestAttribute("userId") Long user){return Result.ok(world.poke(user));}
    @PostMapping("/activity") public Result<WorldSnapshot> activity(@RequestAttribute("userId") Long user,@Valid @RequestBody ActivityRequest r){return Result.ok(world.activity(user,r.type(),r.componentId()));}
    @PostMapping("/settings") public Result<WorldSnapshot> settings(@RequestAttribute("userId") Long user,@Valid @RequestBody SettingsRequest r){return Result.ok(world.settings(user,r.decorationsEnabled));}
    @PostMapping("/placements") public Result<WorldSnapshot> add(@RequestAttribute("userId") Long user,@Valid @RequestBody PlacementRequest r){return Result.ok(world.addPlacement(user,r.template,r.x,r.y,r.version));}
    @PostMapping("/placements/{id}/move") public Result<WorldSnapshot> movePlacement(@RequestAttribute("userId") Long user,@PathVariable String id,@Valid @RequestBody PlacementMoveRequest r){return Result.ok(world.movePlacement(user,id,r.x,r.y,r.version));}
    @PostMapping("/placements/{id}/remove") public Result<WorldSnapshot> remove(@RequestAttribute("userId") Long user,@PathVariable String id,@Valid @RequestBody VersionRequest r){return Result.ok(world.removePlacement(user,id,r.version));}
    @PostMapping("/decorations/{id}/undo") public Result<WorldSnapshot> undo(@RequestAttribute("userId") Long user,@PathVariable String id){return Result.ok(world.decoration(user,id,false));}
    @PostMapping("/decorations/{id}/restore") public Result<WorldSnapshot> restore(@RequestAttribute("userId") Long user,@PathVariable String id){return Result.ok(world.decoration(user,id,true));}
    @PostMapping("/proposals") public Result<WorldSnapshot> propose(@RequestAttribute("userId") Long user,@Valid @RequestBody ProposalRequest r){return Result.ok(world.propose(user,r.template));}
    @PostMapping("/proposals/{id}/relocate") public Result<WorldSnapshot> relocate(@RequestAttribute("userId") Long user,@PathVariable String id,@Valid @RequestBody RelocateRequest r){return Result.ok(world.relocate(user,id,r.x,r.y,r.revision));}
    @PostMapping("/proposals/{id}/respond") public Result<WorldSnapshot> respond(@RequestAttribute("userId") Long user,@PathVariable String id,@Valid @RequestBody ResponseRequest r){return Result.ok(world.respond(user,id,r.decision,r.revision));}
}

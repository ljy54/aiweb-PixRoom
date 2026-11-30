package com.pixroom.room;

import com.pixroom.common.api.Result;
import com.pixroom.common.auth.PublicApi;
import com.pixroom.room.dto.RoomLayoutRequest;
import com.pixroom.room.dto.RoomUpdateRequest;
import com.pixroom.room.vo.RoomVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class RoomController {

    private final RoomService roomService;
    private final com.pixroom.world.WorldService world;

    public RoomController(RoomService roomService,com.pixroom.world.WorldService world) {
        this.roomService = roomService;
        this.world = world;
    }

    @GetMapping("/room")
    public Result<RoomVO> getMine(@RequestAttribute("userId") Long userId) {
        return Result.ok(roomService.getOwned(userId));
    }

    @PutMapping("/room")
    public Result<RoomVO> update(@RequestAttribute("userId") Long userId,
                                 @Valid @RequestBody RoomUpdateRequest request) {
        return Result.ok(roomService.updateMeta(userId, request));
    }

    @PutMapping("/room/placements")
    public Result<RoomVO> saveLayout(@RequestAttribute("userId") Long userId,
                                     @Valid @RequestBody RoomLayoutRequest request) {
        return Result.ok(roomService.saveLayout(userId, request));
    }

    @PublicApi
    @GetMapping("/rooms/{id}")
    public Result<RoomVO> getPublic(@PathVariable("id") Long id,
                                    @RequestAttribute(value = "userId", required = false) Long userId) {
        return Result.ok(roomService.getReadable(id, userId));
    }

    @PostMapping("/rooms/{id}/remix")
    public Result<RoomVO> remix(@RequestAttribute("userId") Long userId, @PathVariable("id") Long id) {
        return Result.ok(roomService.remix(userId, id));
    }
    @PublicApi
    @GetMapping("/rooms/{id}/environment")
    public Result<com.pixroom.world.WorldEnvironment> environment(@PathVariable("id") Long id,
            @RequestAttribute(value="userId",required=false) Long viewer) {
        RoomVO room=roomService.getReadable(id,viewer);
        return Result.ok(world.environment(room.ownerId()));
    }
}

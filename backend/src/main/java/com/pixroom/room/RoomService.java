package com.pixroom.room;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.pixroom.common.exception.ApiException;
import com.pixroom.component.ComponentService;
import com.pixroom.component.vo.ComponentVO;
import com.pixroom.room.dto.PlacementRequest;
import com.pixroom.room.dto.RoomLayoutRequest;
import com.pixroom.room.dto.RoomUpdateRequest;
import com.pixroom.room.entity.Room;
import com.pixroom.room.entity.RoomPlacement;
import com.pixroom.room.mapper.RoomMapper;
import com.pixroom.room.mapper.RoomPlacementMapper;
import com.pixroom.room.vo.PlacementVO;
import com.pixroom.room.vo.RoomVO;
import com.pixroom.pet.PetLifeService;
import com.pixroom.life.LifeRuntimeService;
import com.pixroom.user.entity.AppUser;
import com.pixroom.user.mapper.UserMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class RoomService {

    private final RoomMapper roomMapper;
    private final RoomPlacementMapper placementMapper;
    private final ComponentService componentService;
    private final UserMapper userMapper;
    private final PetLifeService lifeService;
    private final LifeRuntimeService lifeRuntimeService;
    private final com.fasterxml.jackson.databind.ObjectMapper json = new com.fasterxml.jackson.databind.ObjectMapper();

    public RoomService(RoomMapper roomMapper, RoomPlacementMapper placementMapper,
                       ComponentService componentService, UserMapper userMapper,
                       PetLifeService lifeService, LifeRuntimeService lifeRuntimeService) {
        this.roomMapper = roomMapper;
        this.placementMapper = placementMapper;
        this.componentService = componentService;
        this.userMapper = userMapper;
        this.lifeService = lifeService;
        this.lifeRuntimeService = lifeRuntimeService;
    }

    public RoomVO getOwned(long userId) {
        Room room = requireOwned(userId);
        return toVO(room, userId);
    }

    public Room requireOwned(long userId) {
        Room room = roomMapper.selectOne(Wrappers.<Room>lambdaQuery().eq(Room::getUserId, userId));
        if (room == null) {
            throw ApiException.notFound("房间不存在");
        }
        return room;
    }

    @Transactional
    public RoomVO updateMeta(long userId, RoomUpdateRequest request) {
        Room room = requireOwned(userId);
        if (request.name() != null && !request.name().isBlank()) {
            room.setName(request.name().trim());
        }
        if (request.wallStyle() != null) {
            room.setWallStyle(request.wallStyle());
        }
        if (request.floorStyle() != null) {
            room.setFloorStyle(request.floorStyle());
        }
        room.setUpdatedAt(LocalDateTime.now());
        roomMapper.updateById(room);
        return toVO(room, userId);
    }

    @Transactional
    public RoomVO saveLayout(long userId, RoomLayoutRequest request) {
        Room room = roomMapper.selectOne(Wrappers.<Room>lambdaQuery()
                .eq(Room::getUserId, userId)
                .last("FOR UPDATE"));
        if (room == null) {
            throw ApiException.notFound("房间不存在");
        }
        if (!room.getVersion().equals(request.version())) {
            throw new ApiException(40901, 409, "房间已在其他页面更新",
                    Map.of("currentVersion", room.getVersion()));
        }
        List<PlacementRequest> placements = request.placements() == null ? List.of() : request.placements();
        Set<Long> componentIds = new LinkedHashSet<>();
        for (PlacementRequest placement : placements) {
            componentIds.add(placement.componentId());
        }
        Map<Long, ComponentVO> components = componentService.requireRenderable(componentIds, userId);
        RoomValidator.validate(placements, room.getWidth(), room.getHeight(), components);

        placementMapper.delete(Wrappers.<RoomPlacement>lambdaQuery().eq(RoomPlacement::getRoomId, room.getId()));
        int order = 0;
        for (PlacementRequest placement : placements) {
            RoomPlacement row = new RoomPlacement();
            row.setRoomId(room.getId());
            row.setComponentId(placement.componentId());
            row.setX(placement.x());
            row.setY(placement.y());
            row.setLayer(placement.layer() == null ? 3 : placement.layer());
            row.setRotation(placement.rotation() == null ? 0 : placement.rotation());
            row.setZIndex(placement.zIndex() == null ? order++ : placement.zIndex());
            com.pixroom.component.ColorSlots.validateValues(components.get(placement.componentId()).colorSlots(),placement.paletteOverride());
            try { row.setPaletteOverrideJson(placement.paletteOverride() == null ? null : json.writeValueAsString(placement.paletteOverride())); }
            catch (Exception e) { throw ApiException.badRequest("摆放配色格式错误"); }
            row.setCreatedAt(LocalDateTime.now());
            placementMapper.insert(row);
        }
        room.setVersion(room.getVersion() + 1);
        room.setUpdatedAt(LocalDateTime.now());
        roomMapper.updateById(room);
        lifeService.recordRoomEdit(userId, room.getVersion());
        lifeRuntimeService.userChanged(userId, "room-edit");
        return toVO(room, userId);
    }

    public RoomVO getReadable(long roomId, Long viewerId) {
        Room room = roomMapper.selectById(roomId);
        if (room == null) {
            throw ApiException.notFound("房间不存在");
        }
        boolean readable = room.getUserId().equals(viewerId) || "PUBLIC".equals(room.getVisibility());
        if (!readable) {
            throw ApiException.forbidden();
        }
        return toVO(room, viewerId);
    }

    @Transactional
    public RoomVO remix(long userId, long sourceRoomId) {
        Room source = roomMapper.selectById(sourceRoomId);
        if (source == null || !"PUBLIC".equals(source.getVisibility())) {
            throw ApiException.notFound("房间不存在或不可复刻");
        }
        Room mine = roomMapper.selectOne(Wrappers.<Room>lambdaQuery()
                .eq(Room::getUserId, userId)
                .last("FOR UPDATE"));
        if (mine == null) {
            throw ApiException.notFound("房间不存在");
        }
        List<RoomPlacement> sourcePlacements = placementMapper.selectList(Wrappers.<RoomPlacement>lambdaQuery()
                .eq(RoomPlacement::getRoomId, sourceRoomId)
                .orderByAsc(RoomPlacement::getLayer, RoomPlacement::getZIndex));
        placementMapper.delete(Wrappers.<RoomPlacement>lambdaQuery().eq(RoomPlacement::getRoomId, mine.getId()));
        for (RoomPlacement sourceRow : sourcePlacements) {
            RoomPlacement row = new RoomPlacement();
            row.setRoomId(mine.getId());
            row.setComponentId(sourceRow.getComponentId());
            row.setX(sourceRow.getX());
            row.setY(sourceRow.getY());
            row.setLayer(sourceRow.getLayer());
            row.setRotation(sourceRow.getRotation());
            row.setZIndex(sourceRow.getZIndex());
            row.setPaletteOverrideJson(sourceRow.getPaletteOverrideJson());
            row.setCreatedAt(LocalDateTime.now());
            placementMapper.insert(row);
        }
        mine.setName("复刻 · " + source.getName());
        mine.setWallStyle(source.getWallStyle());
        mine.setFloorStyle(source.getFloorStyle());
        mine.setSourceRoomId(source.getId());
        mine.setSourceUserId(source.getUserId());
        mine.setVersion(mine.getVersion() + 1);
        mine.setUpdatedAt(LocalDateTime.now());
        roomMapper.updateById(mine);
        return toVO(mine, userId);
    }

    private RoomVO toVO(Room room, Long viewerId) {
        List<RoomPlacement> placements = placementMapper.selectList(Wrappers.<RoomPlacement>lambdaQuery()
                .eq(RoomPlacement::getRoomId, room.getId())
                .orderByAsc(RoomPlacement::getLayer, RoomPlacement::getY, RoomPlacement::getZIndex));
        Set<Long> componentIds = new LinkedHashSet<>();
        for (RoomPlacement placement : placements) {
            componentIds.add(placement.getComponentId());
        }
        // 渲染房间需要完整像素数据；这里放宽为“作者本人或公开 ACTIVE”，不因组件下架导致房间打不开。
        List<ComponentVO> components = new ArrayList<>();
        if (!componentIds.isEmpty()) {
            components.addAll(componentService.toVOs(
                    componentIds.stream()
                            .map(componentService::requireComponent)
                            .toList()
            ));
        }
        List<PlacementVO> placementVOs = placements.stream()
                .map(p -> new PlacementVO(p.getId(), p.getComponentId(), p.getX(), p.getY(),
                        p.getLayer(), p.getRotation(), p.getZIndex(), readPalette(p.getPaletteOverrideJson())))
                .toList();
        String sourceAuthorNickname = null;
        if (room.getSourceUserId() != null) {
            AppUser sourceAuthor = userMapper.selectById(room.getSourceUserId());
            sourceAuthorNickname = sourceAuthor == null ? null : sourceAuthor.getNickname();
        }
        AppUser owner = userMapper.selectById(room.getUserId());
        return new RoomVO(room.getId(), room.getName(), room.getWidth(), room.getHeight(),
                room.getWallStyle(), room.getFloorStyle(), room.getVersion(), room.getVisibility(),
                room.getSourceRoomId(), room.getSourceUserId(), sourceAuthorNickname,
                room.getUserId(), owner == null ? "未知用户" : owner.getNickname(),
                placementVOs, components, room.getUpdatedAt());
    }
    private Map<String,String> readPalette(String data) {
        try { return data == null ? Map.of() : json.readValue(data,new com.fasterxml.jackson.core.type.TypeReference<Map<String,String>>(){}); }
        catch (Exception e) { return Map.of(); }
    }
}

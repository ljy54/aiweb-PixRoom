package com.pixroom.component;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pixroom.common.api.PageResult;
import com.pixroom.common.exception.ApiException;
import com.pixroom.component.dto.ComponentSaveRequest;
import com.pixroom.component.entity.PixelComponent;
import com.pixroom.component.entity.UserComponent;
import com.pixroom.component.mapper.PixelComponentMapper;
import com.pixroom.component.mapper.UserComponentMapper;
import com.pixroom.component.vo.AuthorVO;
import com.pixroom.component.vo.ComponentVO;
import com.pixroom.component.vo.PixelDataVO;
import com.pixroom.user.entity.AppUser;
import com.pixroom.user.mapper.UserMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class ComponentService {

    private final PixelComponentMapper componentMapper;
    private final UserComponentMapper userComponentMapper;
    private final UserMapper userMapper;
    private final ObjectMapper objectMapper;
    @org.springframework.beans.factory.annotation.Autowired private ComponentPartsStore partsStore;

    public ComponentService(PixelComponentMapper componentMapper, UserComponentMapper userComponentMapper,
                            UserMapper userMapper, ObjectMapper objectMapper) {
        this.componentMapper = componentMapper;
        this.userComponentMapper = userComponentMapper;
        this.userMapper = userMapper;
        this.objectMapper = objectMapper;
    }

    public PageResult<ComponentVO> list(String category, String q, String sort, int page, int pageSize, Long viewerId) {
        return list(category,q,sort,page,pageSize,viewerId,false);
    }
    public PageResult<ComponentVO> list(String category, String q, String sort, int page, int pageSize, Long viewerId, boolean templates) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(50, Math.max(1, pageSize));
        var query = Wrappers.<PixelComponent>lambdaQuery()
                .eq(PixelComponent::getStatus, "ACTIVE")
                .eq(PixelComponent::getVisibility, "PUBLIC");
        if (category != null && !category.isBlank() && !"ALL".equalsIgnoreCase(category)) {
            query.eq(PixelComponent::getCategory, category.toUpperCase());
        }
        if (templates) query.eq(PixelComponent::getIsTemplate,1);
        if (q != null && !q.isBlank()) {
            query.like(PixelComponent::getName, q.trim());
        }
        if ("popular".equalsIgnoreCase(sort)) {
            query.orderByDesc(PixelComponent::getUsageCount).orderByDesc(PixelComponent::getId);
        } else {
            query.orderByDesc(PixelComponent::getCreatedAt).orderByDesc(PixelComponent::getId);
        }
        IPage<PixelComponent> result = componentMapper.selectPage(new Page<>(safePage, safeSize), query);
        return PageResult.of(toVOs(result.getRecords()), result.getTotal(), safePage, safeSize);
    }

    public ComponentVO get(long id, Long viewerId) {
        PixelComponent component = requireComponent(id);
        boolean visible = "ACTIVE".equals(component.getStatus()) && "PUBLIC".equals(component.getVisibility());
        if (!visible && (viewerId == null || !viewerId.equals(component.getAuthorId()))) {
            throw ApiException.notFound("组件不存在");
        }
        return toVO(component, authorMap(List.of(component)));
    }

    @Transactional
    public ComponentVO create(long userId, ComponentSaveRequest request) {
        ComponentValidator.validate(request);
        LocalDateTime now = LocalDateTime.now();
        PixelComponent component = new PixelComponent();
        component.setAuthorId(userId);
        applyRequest(component, request);
        component.setStatus("DRAFT");
        component.setVisibility(normalizeVisibility(request.visibility()));
        component.setRemixOf(null);
        component.setUsageCount(0);
        component.setCreatedAt(now);
        component.setUpdatedAt(now);
        componentMapper.insert(component);
        bindInventory(userId, component.getId(), "CREATED");
        partsStore.save(component.getId(), request.parts());
        return toVO(component, authorMap(List.of(component)));
    }

    @Transactional
    public ComponentVO update(long userId, long id, ComponentSaveRequest request) {
        PixelComponent component = requireOwned(userId, id);
        if (!"DRAFT".equals(component.getStatus())) {
            throw ApiException.badRequest("已发布的组件不能直接修改，请基于它创建 remix");
        }
        ComponentValidator.validate(request);
        applyRequest(component, request);
        component.setVisibility(normalizeVisibility(request.visibility()));
        component.setUpdatedAt(LocalDateTime.now());
        componentMapper.updateById(component);
        partsStore.save(component.getId(), request.parts());
        return toVO(component, authorMap(List.of(component)));
    }

    @Transactional
    public ComponentVO publish(long userId, long id) {
        PixelComponent component = requireOwned(userId, id);
        if ("ACTIVE".equals(component.getStatus())) {
            return toVO(component, authorMap(List.of(component)));
        }
        component.setStatus("ACTIVE");
        component.setVisibility("PUBLIC");
        component.setUpdatedAt(LocalDateTime.now());
        componentMapper.updateById(component);
        bindInventory(userId, component.getId(), "CREATED");
        return toVO(component, authorMap(List.of(component)));
    }

    @Transactional
    public ComponentVO remix(long userId, long id) {
        PixelComponent source = requireComponent(id);
        if (!"ACTIVE".equals(source.getStatus()) || !"PUBLIC".equals(source.getVisibility())) {
            throw ApiException.notFound("组件不存在或不可复用");
        }
        LocalDateTime now = LocalDateTime.now();
        PixelComponent copy = new PixelComponent();
        copy.setAuthorId(userId);
        copy.setName(source.getName());
        copy.setCategory(source.getCategory());
        copy.setWidth(source.getWidth());
        copy.setHeight(source.getHeight());
        copy.setPaletteJson(source.getPaletteJson());
        copy.setPixelsJson(source.getPixelsJson());
        copy.setAnchorX(source.getAnchorX());
        copy.setAnchorY(source.getAnchorY());
        copy.setFootprintW(source.getFootprintW());
        copy.setFootprintH(source.getFootprintH());
        copy.setLayer(source.getLayer());
        copy.setTagsJson(source.getTagsJson());
        copy.setKind(source.getKind());
        copy.setIsTemplate(0);
        copy.setColorSlotsJson(source.getColorSlotsJson());
        copy.setVisibility("PRIVATE");
        copy.setStatus("DRAFT");
        copy.setRemixOf(source.getId());
        copy.setUsageCount(0);
        copy.setCreatedAt(now);
        copy.setUpdatedAt(now);
        componentMapper.insert(copy);
        partsStore.copy(source.getId(),copy.getId());
        bindInventory(userId, copy.getId(), "REMIX");
        return toVO(copy, authorMap(List.of(copy)));
    }

    @Transactional
    public ComponentVO useTemplate(long userId, long id) {
        PixelComponent source = requireComponent(id);
        if (!Integer.valueOf(1).equals(source.getIsTemplate())) throw ApiException.badRequest("该组件不是模板");
        ComponentVO copy = remix(userId,id);
        // Atomic increment: simultaneous use by different accounts cannot lose statistics.
        componentMapper.update(null, Wrappers.<PixelComponent>lambdaUpdate().eq(PixelComponent::getId,id).setSql("usage_count = usage_count + 1"));
        return copy;
    }
    @Transactional
    public ComponentVO palette(long userId, long id, Map<String,String> values) {
        PixelComponent component = requireOwned(userId,id);
        if (!"DRAFT".equals(component.getStatus())) throw ApiException.badRequest("请先 remix 已发布组件");
        ColorSlots slots = slots(component);
        if (slots == null) throw ApiException.badRequest("该组件没有色槽");
        ColorSlots.validateValues(slots,values);
        try { component.setColorSlotsJson(objectMapper.writeValueAsString(new ColorSlots(1,slots.slots(),values == null ? Map.of() : values))); }
        catch (Exception e) { throw ApiException.badRequest("配色格式错误"); }
        component.setUpdatedAt(LocalDateTime.now()); componentMapper.updateById(component);
        return toVO(component,authorMap(List.of(component)));
    }
    private ColorSlots slots(PixelComponent component) {
        try { return component.getColorSlotsJson() == null ? null : objectMapper.readValue(component.getColorSlotsJson(),ColorSlots.class); }
        catch (Exception e) { return null; }
    }

    @Transactional
    public void use(long userId, long id) {
        PixelComponent component = requireComponent(id);
        boolean usable = ("ACTIVE".equals(component.getStatus()) && "PUBLIC".equals(component.getVisibility()))
                || userId == component.getAuthorId();
        if (!usable) {
            throw ApiException.notFound("组件不存在或不可使用");
        }
        boolean inserted = bindInventory(userId, component.getId(), userId == component.getAuthorId() ? "CREATED" : "IMPORTED");
        if (inserted && userId != component.getAuthorId()) {
            component.setUsageCount(component.getUsageCount() + 1);
            componentMapper.updateById(component);
        }
    }

    @Transactional
    public void delete(long userId, long id) {
        PixelComponent component = requireOwned(userId, id);
        if ("DRAFT".equals(component.getStatus())) {
            userComponentMapper.delete(Wrappers.<UserComponent>lambdaQuery()
                    .eq(UserComponent::getComponentId, component.getId()));
            componentMapper.deleteById(component.getId());
        } else {
            component.setStatus("HIDDEN");
            component.setVisibility("PRIVATE");
            component.setUpdatedAt(LocalDateTime.now());
            componentMapper.updateById(component);
        }
    }

    public PageResult<ComponentVO> mine(long userId, int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(50, Math.max(1, pageSize));
        IPage<PixelComponent> result = componentMapper.selectPage(new Page<>(safePage, safeSize),
                Wrappers.<PixelComponent>lambdaQuery()
                        .eq(PixelComponent::getAuthorId, userId)
                        .orderByDesc(PixelComponent::getUpdatedAt));
        return PageResult.of(toVOs(result.getRecords()), result.getTotal(), safePage, safeSize);
    }

    @Transactional
    public void removeInventory(long userId, long componentId) {
        userComponentMapper.delete(Wrappers.<UserComponent>lambdaQuery()
                .eq(UserComponent::getUserId, userId)
                .eq(UserComponent::getComponentId, componentId));
    }

    public List<ComponentVO> inventory(long userId) {
        List<UserComponent> rows = userComponentMapper.selectList(Wrappers.<UserComponent>lambdaQuery()
                .eq(UserComponent::getUserId, userId)
                .orderByDesc(UserComponent::getCreatedAt));
        if (rows.isEmpty()) {
            return List.of();
        }
        List<Long> ids = rows.stream().map(UserComponent::getComponentId).toList();
        Map<Long, PixelComponent> components = componentMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(PixelComponent::getId, Function.identity()));
        List<PixelComponent> ordered = ids.stream().map(components::get).filter(c -> c != null).toList();
        return toVOs(ordered);
    }

    /**
     * 房间保存/渲染用：返回可见组件（公开 ACTIVE 或本人拥有），缺失则报错。
     */
    public Map<Long, ComponentVO> requireRenderable(Set<Long> ids, long userId) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        List<PixelComponent> components = componentMapper.selectBatchIds(ids);
        Map<Long, ComponentVO> result = new LinkedHashMap<>();
        Map<Long, AuthorVO> authors = authorMap(components);
        for (PixelComponent component : components) {
            boolean visible = ("ACTIVE".equals(component.getStatus()) && "PUBLIC".equals(component.getVisibility()))
                    || userId == component.getAuthorId();
            if (!visible) {
                throw ApiException.badRequest("房间中包含不可用的组件");
            }
            result.put(component.getId(), toVO(component, authors));
        }
        if (result.size() != ids.size()) {
            throw ApiException.badRequest("房间中包含不存在的组件");
        }
        return result;
    }

    public List<ComponentVO> toVOs(List<PixelComponent> components) {
        Map<Long, AuthorVO> authors = authorMap(components);
        return components.stream().map(c -> toVO(c, authors)).toList();
    }

    private Map<Long, AuthorVO> authorMap(List<PixelComponent> components) {
        Set<Long> authorIds = components.stream().map(PixelComponent::getAuthorId).collect(Collectors.toSet());
        if (authorIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, AuthorVO> map = new HashMap<>();
        for (AppUser user : userMapper.selectBatchIds(authorIds)) {
            map.put(user.getId(), new AuthorVO(user.getId(), user.getNickname(),
                    user.getAvatarMediaId() == null ? null : "/media/" + user.getAvatarMediaId()));
        }
        return map;
    }

    public ComponentVO toVO(PixelComponent component, Map<Long, AuthorVO> authors) {
        List<String> palette;
        List<Integer> data;
        List<String> tags;
        try {
            palette = objectMapper.readValue(component.getPaletteJson(), new TypeReference<>() {
            });
            data = objectMapper.readValue(component.getPixelsJson(), new TypeReference<>() {
            });
            tags = component.getTagsJson() == null ? List.of()
                    : objectMapper.readValue(component.getTagsJson(), new TypeReference<>() {
            });
        } catch (Exception e) {
            palette = new ArrayList<>();
            data = new ArrayList<>();
            tags = new ArrayList<>();
        }
        AuthorVO author = authors.getOrDefault(component.getAuthorId(),
                new AuthorVO(component.getAuthorId(), "未知作者", null));
        return new ComponentVO(
                component.getId(), component.getName(), component.getCategory(),
                component.getWidth(), component.getHeight(),
                new PixelDataVO(component.getWidth(), component.getHeight(), slots(component) == null ? palette : slots(component).apply(palette,null), data),
                author,
                component.getAnchorX(), component.getAnchorY(),
                component.getFootprintW(), component.getFootprintH(),
                component.getLayer(), tags,
                component.getVisibility(), component.getStatus(), component.getUsageCount(),
                component.getRemixOf(), component.getCreatedAt(),
                partsStore == null ? List.of() : partsStore.read(component.getId()),
                partsStore == null ? List.of() : partsStore.interactions(component.getId()),
                Integer.valueOf(1).equals(component.getIsTemplate()), slots(component),
                new PixelDataVO(component.getWidth(),component.getHeight(),palette,data)
        );
    }

    public PixelComponent requireComponent(long id) {
        PixelComponent component = componentMapper.selectById(id);
        if (component == null) {
            throw ApiException.notFound("组件不存在");
        }
        return component;
    }

    private PixelComponent requireOwned(long userId, long id) {
        PixelComponent component = requireComponent(id);
        if (!component.getAuthorId().equals(userId)) {
            throw ApiException.forbidden();
        }
        return component;
    }

    private void applyRequest(PixelComponent component, ComponentSaveRequest request) {
        if (request.isTemplate() != null) component.setIsTemplate(request.isTemplate() ? 1 : 0);
        else if (component.getIsTemplate() == null) component.setIsTemplate(0);
        if (component.getKind() == null) component.setKind("SOLID");
        component.setName(request.name().trim());
        component.setCategory(request.category().toUpperCase());
        component.setWidth(request.width());
        component.setHeight(request.height());
        component.setAnchorX(request.anchorX() == null ? 0 : request.anchorX());
        component.setAnchorY(request.anchorY() == null ? 0 : request.anchorY());
        component.setFootprintW(request.footprintW() == null ? 1 : request.footprintW());
        component.setFootprintH(request.footprintH() == null ? 1 : request.footprintH());
        component.setLayer(request.layer() == null ? 3 : request.layer());
        try {
            component.setPaletteJson(objectMapper.writeValueAsString(request.palette()));
            component.setPixelsJson(objectMapper.writeValueAsString(request.data()));
            component.setTagsJson(objectMapper.writeValueAsString(request.tags() == null ? List.of() : request.tags()));
            // Old clients preserve existing slot metadata; new clients send an explicit empty definition to remove it.
            if (request.colorSlots() != null) component.setColorSlotsJson(objectMapper.writeValueAsString(ColorSlots.validate(request.colorSlots(),request.palette(), request.parts() == null ? (component.getId() == null ? List.of() : partsStore.read(component.getId())) : request.parts())));
        } catch (Exception e) {
            throw ApiException.badRequest("组件数据格式不正确");
        }
    }

    private boolean bindInventory(long userId, long componentId, String source) {
        UserComponent uc = new UserComponent();
        uc.setUserId(userId);
        uc.setComponentId(componentId);
        uc.setSource(source);
        uc.setCreatedAt(LocalDateTime.now());
        try {
            userComponentMapper.insert(uc);
            return true;
        } catch (DuplicateKeyException ignored) {
            return false;
        }
    }

    private String normalizeVisibility(String visibility) {
        return "PUBLIC".equalsIgnoreCase(visibility) ? "PUBLIC" : "PRIVATE";
    }
}

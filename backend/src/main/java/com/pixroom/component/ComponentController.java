package com.pixroom.component;

import com.pixroom.common.api.PageResult;
import com.pixroom.common.api.Result;
import com.pixroom.common.auth.PublicApi;
import com.pixroom.component.dto.ComponentSaveRequest;
import com.pixroom.component.vo.ComponentVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api")
public class ComponentController {

    private final ComponentService componentService;

    public ComponentController(ComponentService componentService) {
        this.componentService = componentService;
    }

    @PublicApi
    @GetMapping("/components")
    public Result<PageResult<ComponentVO>> list(@RequestParam(defaultValue = "ALL") String category,
                                                @RequestParam(required = false) String q,
                                                @RequestParam(defaultValue = "latest") String sort,
                                                @RequestParam(defaultValue = "1") int page,
                                                @RequestParam(defaultValue = "20") int pageSize,
                                                @RequestAttribute(value = "userId", required = false) Long userId) {
        return Result.ok(componentService.list(category, q, sort, page, pageSize, userId));
    }

    @PublicApi
    @GetMapping("/components/{id}")
    public Result<ComponentVO> get(@PathVariable("id") Long id,
                                   @RequestAttribute(value = "userId", required = false) Long userId) {
        return Result.ok(componentService.get(id, userId));
    }

    @PublicApi
    @GetMapping("/components/templates")
    public Result<PageResult<ComponentVO>> templates(@RequestParam(defaultValue="ALL") String category,
            @RequestParam(required=false) String q, @RequestParam(defaultValue="latest") String sort,
            @RequestParam(defaultValue="1") int page, @RequestParam(defaultValue="20") int pageSize) {
        return Result.ok(componentService.list(category,q,sort,page,pageSize,null,true));
    }
    @PostMapping("/components/{id}/use-template")
    public Result<ComponentVO> useTemplate(@RequestAttribute("userId") Long userId,@PathVariable("id") Long id) {
        return Result.ok(componentService.useTemplate(userId,id));
    }
    @PutMapping("/components/{id}/palette")
    public Result<ComponentVO> palette(@RequestAttribute("userId") Long userId,@PathVariable("id") Long id,
            @RequestBody java.util.Map<String,String> values) { return Result.ok(componentService.palette(userId,id,values)); }

    @PostMapping("/components")
    public Result<ComponentVO> create(@RequestAttribute("userId") Long userId,
                                      @Valid @RequestBody ComponentSaveRequest request) {
        return Result.ok(componentService.create(userId, request));
    }

    @PutMapping("/components/{id}")
    public Result<ComponentVO> update(@RequestAttribute("userId") Long userId,
                                      @PathVariable("id") Long id,
                                      @Valid @RequestBody ComponentSaveRequest request) {
        return Result.ok(componentService.update(userId, id, request));
    }

    @PostMapping("/components/{id}/publish")
    public Result<ComponentVO> publish(@RequestAttribute("userId") Long userId, @PathVariable("id") Long id) {
        return Result.ok(componentService.publish(userId, id));
    }

    @PostMapping("/components/{id}/remix")
    public Result<ComponentVO> remix(@RequestAttribute("userId") Long userId, @PathVariable("id") Long id) {
        return Result.ok(componentService.remix(userId, id));
    }

    @PostMapping("/components/{id}/use")
    public Result<Void> use(@RequestAttribute("userId") Long userId, @PathVariable("id") Long id) {
        componentService.use(userId, id);
        return Result.ok();
    }

    @DeleteMapping("/components/{id}")
    public Result<Void> delete(@RequestAttribute("userId") Long userId, @PathVariable("id") Long id) {
        componentService.delete(userId, id);
        return Result.ok();
    }

    @GetMapping("/me/components")
    public Result<PageResult<ComponentVO>> mine(@RequestAttribute("userId") Long userId,
                                                @RequestParam(defaultValue = "1") int page,
                                                @RequestParam(defaultValue = "20") int pageSize) {
        return Result.ok(componentService.mine(userId, page, pageSize));
    }

    @DeleteMapping("/me/components/inventory/{id}")
    public Result<Void> removeInventory(@RequestAttribute("userId") Long userId, @PathVariable("id") Long id) {
        componentService.removeInventory(userId, id);
        return Result.ok();
    }

    @GetMapping("/me/components/inventory")
    public Result<List<ComponentVO>> inventory(@RequestAttribute("userId") Long userId) {
        return Result.ok(componentService.inventory(userId));
    }
}

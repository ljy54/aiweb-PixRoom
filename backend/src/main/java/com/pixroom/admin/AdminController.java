package com.pixroom.admin;

import com.pixroom.common.api.PageResult;
import com.pixroom.common.api.Result;
import com.pixroom.common.auth.AdminOnly;
import com.pixroom.community.dto.ResolveReportRequest;
import com.pixroom.community.vo.PostSummaryVO;
import com.pixroom.community.vo.ReportVO;
import com.pixroom.component.vo.ComponentVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@AdminOnly
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final AdminService adminService;

    public AdminController(AdminService adminService) {
        this.adminService = adminService;
    }

    @GetMapping("/reports")
    public Result<PageResult<ReportVO>> reports(@RequestParam(defaultValue = "OPEN") String status,
                                                @RequestParam(defaultValue = "1") int page,
                                                @RequestParam(defaultValue = "20") int pageSize) {
        return Result.ok(adminService.reports(status, page, pageSize));
    }

    @PostMapping("/reports/{id}/resolve")
    public Result<ReportVO> resolve(@RequestAttribute("userId") Long adminId,
                                    @PathVariable("id") Long id,
                                    @Valid @RequestBody ResolveReportRequest request) {
        return Result.ok(adminService.resolveReport(adminId, id, request.action()));
    }

    @GetMapping("/posts")
    public Result<PageResult<PostSummaryVO>> posts(@RequestParam(defaultValue = "ALL") String status,
                                                   @RequestParam(defaultValue = "1") int page,
                                                   @RequestParam(defaultValue = "20") int pageSize) {
        return Result.ok(adminService.posts(status, page, pageSize));
    }

    @PostMapping("/posts/{id}/hide")
    public Result<Void> hidePost(@RequestAttribute("userId") Long adminId, @PathVariable("id") Long id) {
        adminService.hidePost(adminId, id, true);
        return Result.ok();
    }

    @PostMapping("/posts/{id}/restore")
    public Result<Void> restorePost(@RequestAttribute("userId") Long adminId, @PathVariable("id") Long id) {
        adminService.hidePost(adminId, id, false);
        return Result.ok();
    }

    @GetMapping("/components")
    public Result<PageResult<ComponentVO>> components(@RequestParam(defaultValue = "ALL") String status,
                                                      @RequestParam(defaultValue = "1") int page,
                                                      @RequestParam(defaultValue = "20") int pageSize) {
        return Result.ok(adminService.components(status, page, pageSize));
    }

    @PostMapping("/components/{id}/hide")
    public Result<Void> hideComponent(@RequestAttribute("userId") Long adminId, @PathVariable("id") Long id) {
        adminService.hideComponent(adminId, id, true);
        return Result.ok();
    }

    @PostMapping("/components/{id}/restore")
    public Result<Void> restoreComponent(@RequestAttribute("userId") Long adminId, @PathVariable("id") Long id) {
        adminService.hideComponent(adminId, id, false);
        return Result.ok();
    }

    @PostMapping("/users/{id}/ban")
    public Result<Void> ban(@RequestAttribute("userId") Long adminId, @PathVariable("id") Long id) {
        adminService.banUser(adminId, id, true);
        return Result.ok();
    }

    @PostMapping("/users/{id}/unban")
    public Result<Void> unban(@RequestAttribute("userId") Long adminId, @PathVariable("id") Long id) {
        adminService.banUser(adminId, id, false);
        return Result.ok();
    }
}

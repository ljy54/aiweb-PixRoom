package com.pixroom.admin;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.pixroom.common.api.PageResult;
import com.pixroom.common.exception.ApiException;
import com.pixroom.community.entity.CommunityPost;
import com.pixroom.community.entity.ContentReport;
import com.pixroom.community.mapper.CommunityPostMapper;
import com.pixroom.community.mapper.ContentReportMapper;
import com.pixroom.community.vo.PostSummaryVO;
import com.pixroom.community.vo.ReportVO;
import com.pixroom.component.ComponentService;
import com.pixroom.component.entity.PixelComponent;
import com.pixroom.component.mapper.PixelComponentMapper;
import com.pixroom.component.vo.AuthorVO;
import com.pixroom.component.vo.ComponentVO;
import com.pixroom.user.entity.AppUser;
import com.pixroom.user.mapper.UserMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class AdminService {

    private static final Logger log = LoggerFactory.getLogger(AdminService.class);

    private final ContentReportMapper reportMapper;
    private final CommunityPostMapper postMapper;
    private final PixelComponentMapper componentMapper;
    private final UserMapper userMapper;
    private final ComponentService componentService;

    public AdminService(ContentReportMapper reportMapper, CommunityPostMapper postMapper,
                        PixelComponentMapper componentMapper, UserMapper userMapper,
                        ComponentService componentService) {
        this.reportMapper = reportMapper;
        this.postMapper = postMapper;
        this.componentMapper = componentMapper;
        this.userMapper = userMapper;
        this.componentService = componentService;
    }

    public PageResult<ReportVO> reports(String status, int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(50, Math.max(1, pageSize));
        var query = Wrappers.<ContentReport>lambdaQuery().orderByDesc(ContentReport::getCreatedAt);
        if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status)) {
            query.eq(ContentReport::getStatus, status.toUpperCase());
        }
        IPage<ContentReport> result = reportMapper.selectPage(new Page<>(safePage, safeSize), query);
        Set<Long> reporterIds = result.getRecords().stream().map(ContentReport::getReporterId).collect(Collectors.toSet());
        Map<Long, AppUser> users = reporterIds.isEmpty() ? Map.of()
                : userMapper.selectBatchIds(reporterIds).stream().collect(Collectors.toMap(AppUser::getId, Function.identity()));
        List<ReportVO> rows = result.getRecords().stream()
                .map(row -> new ReportVO(row.getId(), row.getTargetType(), row.getTargetId(), row.getReason(),
                        row.getDetail(), row.getStatus(), row.getReporterId(),
                        users.containsKey(row.getReporterId()) ? users.get(row.getReporterId()).getNickname() : "未知用户",
                        row.getCreatedAt()))
                .toList();
        return PageResult.of(rows, result.getTotal(), safePage, safeSize);
    }

    @Transactional
    public ReportVO resolveReport(long adminId, long reportId, String action) {
        ContentReport report = reportMapper.selectById(reportId);
        if (report == null) {
            throw ApiException.notFound("举报不存在");
        }
        if (!"OPEN".equals(report.getStatus())) {
            throw ApiException.duplicate("该举报已处理");
        }
        report.setStatus("REJECTED".equalsIgnoreCase(action) ? "REJECTED" : "RESOLVED");
        report.setHandledBy(adminId);
        report.setHandledAt(LocalDateTime.now());
        reportMapper.updateById(report);
        log.info("admin={} resolveReport id={} status={}", adminId, reportId, report.getStatus());
        AppUser reporter = userMapper.selectById(report.getReporterId());
        return new ReportVO(report.getId(), report.getTargetType(), report.getTargetId(), report.getReason(),
                report.getDetail(), report.getStatus(), report.getReporterId(),
                reporter == null ? "未知用户" : reporter.getNickname(), report.getCreatedAt());
    }

    public PageResult<PostSummaryVO> posts(String status, int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(50, Math.max(1, pageSize));
        var query = Wrappers.<CommunityPost>lambdaQuery().orderByDesc(CommunityPost::getId);
        if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status)) {
            query.eq(CommunityPost::getStatus, status.toUpperCase());
        }
        IPage<CommunityPost> result = postMapper.selectPage(new Page<>(safePage, safeSize), query);
        Set<Long> authorIds = result.getRecords().stream().map(CommunityPost::getUserId).collect(Collectors.toSet());
        Map<Long, AppUser> users = authorIds.isEmpty() ? Map.of()
                : userMapper.selectBatchIds(authorIds).stream().collect(Collectors.toMap(AppUser::getId, Function.identity()));
        List<PostSummaryVO> rows = result.getRecords().stream().map(post -> {
            AppUser author = users.get(post.getUserId());
            AuthorVO authorVO = author == null ? new AuthorVO(0L, "已注销用户", null)
                    : new AuthorVO(author.getId(), author.getNickname(),
                    author.getAvatarMediaId() == null ? null : "/media/" + author.getAvatarMediaId());
            return new PostSummaryVO(post.getId(), post.getType(), post.getTitle(),
                    post.getMediaId() == null ? null : "/media/" + post.getMediaId(), authorVO,
                    post.getLikeCount(), post.getCommentCount(), false, post.getStatus(), post.getCreatedAt());
        }).toList();
        return PageResult.of(rows, result.getTotal(), safePage, safeSize);
    }

    @Transactional
    public void hidePost(long adminId, long postId, boolean hide) {
        CommunityPost post = postMapper.selectById(postId);
        if (post == null) {
            throw ApiException.notFound("帖子不存在");
        }
        post.setStatus(hide ? "HIDDEN" : "ACTIVE");
        post.setUpdatedAt(LocalDateTime.now());
        postMapper.updateById(post);
        log.info("admin={} {} postId={}", adminId, hide ? "hide" : "restore", postId);
    }

    public PageResult<ComponentVO> components(String status, int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(50, Math.max(1, pageSize));
        var query = Wrappers.<PixelComponent>lambdaQuery().orderByDesc(PixelComponent::getId);
        if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status)) {
            query.eq(PixelComponent::getStatus, status.toUpperCase());
        }
        IPage<PixelComponent> result = componentMapper.selectPage(new Page<>(safePage, safeSize), query);
        return PageResult.of(componentService.toVOs(result.getRecords()), result.getTotal(), safePage, safeSize);
    }

    @Transactional
    public void hideComponent(long adminId, long componentId, boolean hide) {
        PixelComponent component = componentMapper.selectById(componentId);
        if (component == null) {
            throw ApiException.notFound("组件不存在");
        }
        component.setStatus(hide ? "HIDDEN" : "ACTIVE");
        component.setUpdatedAt(LocalDateTime.now());
        componentMapper.updateById(component);
        log.info("admin={} {} componentId={}", adminId, hide ? "hide" : "restore", componentId);
    }

    @Transactional
    public void banUser(long adminId, long userId, boolean ban) {
        AppUser user = userMapper.selectById(userId);
        if (user == null) {
            throw ApiException.notFound("用户不存在");
        }
        if (user.isAdmin()) {
            throw ApiException.forbidden();
        }
        user.setStatus(ban ? "BANNED" : "ACTIVE");
        user.setUpdatedAt(LocalDateTime.now());
        userMapper.updateById(user);
        log.info("admin={} {} userId={}", adminId, ban ? "ban" : "unban", userId);
    }
}

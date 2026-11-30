package com.pixroom.community;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.pixroom.common.api.PageResult;
import com.pixroom.common.exception.ApiException;
import com.pixroom.common.util.RateLimiter;
import com.pixroom.community.dto.CommentCreateRequest;
import com.pixroom.community.dto.PostCreateRequest;
import com.pixroom.community.dto.ReportCreateRequest;
import com.pixroom.community.entity.CommunityPost;
import com.pixroom.community.entity.ContentReport;
import com.pixroom.community.entity.PostCollect;
import com.pixroom.community.entity.PostComment;
import com.pixroom.community.entity.PostLike;
import com.pixroom.community.mapper.CommunityPostMapper;
import com.pixroom.community.mapper.ContentReportMapper;
import com.pixroom.community.mapper.PostCollectMapper;
import com.pixroom.community.mapper.PostCommentMapper;
import com.pixroom.community.mapper.PostLikeMapper;
import com.pixroom.community.vo.CommentVO;
import com.pixroom.community.vo.FeedVO;
import com.pixroom.community.vo.PostDetailVO;
import com.pixroom.community.vo.PostSummaryVO;
import com.pixroom.community.vo.RoomBriefVO;
import com.pixroom.component.ComponentService;
import com.pixroom.component.entity.PixelComponent;
import com.pixroom.component.mapper.PixelComponentMapper;
import com.pixroom.component.vo.AuthorVO;
import com.pixroom.component.vo.ComponentVO;
import com.pixroom.media.MediaService;
import com.pixroom.pet.entity.Pet;
import com.pixroom.pet.mapper.PetMapper;
import com.pixroom.room.entity.Room;
import com.pixroom.room.mapper.RoomMapper;
import com.pixroom.user.entity.AppUser;
import com.pixroom.user.mapper.UserMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class PostService {

    private final CommunityPostMapper postMapper;
    private final PostLikeMapper likeMapper;
    private final PostCommentMapper commentMapper;
    private final PostCollectMapper collectMapper;
    private final ContentReportMapper reportMapper;
    private final PixelComponentMapper componentMapper;
    private final RoomMapper roomMapper;
    private final PetMapper petMapper;
    private final UserMapper userMapper;
    private final ComponentService componentService;
    private final MediaService mediaService;
    private final RateLimiter rateLimiter;

    public PostService(CommunityPostMapper postMapper, PostLikeMapper likeMapper, PostCommentMapper commentMapper,
                       PostCollectMapper collectMapper, ContentReportMapper reportMapper,
                       PixelComponentMapper componentMapper, RoomMapper roomMapper, PetMapper petMapper,
                       UserMapper userMapper, ComponentService componentService,
                       MediaService mediaService, RateLimiter rateLimiter) {
        this.postMapper = postMapper;
        this.likeMapper = likeMapper;
        this.commentMapper = commentMapper;
        this.collectMapper = collectMapper;
        this.reportMapper = reportMapper;
        this.componentMapper = componentMapper;
        this.roomMapper = roomMapper;
        this.petMapper = petMapper;
        this.userMapper = userMapper;
        this.componentService = componentService;
        this.mediaService = mediaService;
        this.rateLimiter = rateLimiter;
    }

    public FeedVO feed(String type, Long cursor, int limit, long viewerId) {
        int safeLimit = Math.min(50, Math.max(1, limit));
        String normalizedType = type == null || type.isBlank() ? "ALL" : type.toUpperCase();
        var query = Wrappers.<CommunityPost>lambdaQuery()
                .eq(CommunityPost::getStatus, "ACTIVE")
                .inSql(CommunityPost::getUserId, "select id from app_user where status = 'ACTIVE'");
        if (!"ALL".equals(normalizedType)) {
            query.eq(CommunityPost::getType, normalizedType);
        }
        if (cursor != null) {
            query.lt(CommunityPost::getId, cursor);
        }
        query.orderByDesc(CommunityPost::getId).last("limit " + (safeLimit + 1));
        List<CommunityPost> rows = postMapper.selectList(query);
        boolean hasMore = rows.size() > safeLimit;
        List<CommunityPost> items = hasMore ? rows.subList(0, safeLimit) : rows;
        Set<Long> liked = likedPostIds(viewerId, items.stream().map(CommunityPost::getId).toList());
        Map<Long, AuthorVO> authors = authorMap(items.stream().map(CommunityPost::getUserId).collect(Collectors.toSet()));
        List<PostSummaryVO> summaries = items.stream()
                .map(post -> new PostSummaryVO(post.getId(), post.getType(), post.getTitle(),
                        coverUrl(post.getMediaId()), authors.get(post.getUserId()),
                        intValue(post.getLikeCount()), intValue(post.getCommentCount()),
                        liked.contains(post.getId()), post.getStatus(), post.getCreatedAt()))
                .toList();
        Long nextCursor = items.isEmpty() ? null : items.get(items.size() - 1).getId();
        return new FeedVO(summaries, nextCursor, hasMore);
    }

    public PageResult<PostSummaryVO> myPosts(long userId, String type, int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(50, Math.max(1, pageSize));
        var query = Wrappers.<CommunityPost>lambdaQuery()
                .eq(CommunityPost::getUserId, userId)
                .eq(CommunityPost::getStatus, "ACTIVE")
                .orderByDesc(CommunityPost::getId);
        if (type != null && !type.isBlank() && !"ALL".equalsIgnoreCase(type)) {
            query.eq(CommunityPost::getType, type.toUpperCase());
        }
        IPage<CommunityPost> result = postMapper.selectPage(new Page<>(safePage, safeSize), query);
        Set<Long> liked = likedPostIds(userId, result.getRecords().stream().map(CommunityPost::getId).toList());
        Map<Long, AuthorVO> authors = authorMap(Set.of(userId));
        List<PostSummaryVO> rows = result.getRecords().stream()
                .map(post -> new PostSummaryVO(post.getId(), post.getType(), post.getTitle(),
                        coverUrl(post.getMediaId()), authors.get(post.getUserId()),
                        intValue(post.getLikeCount()), intValue(post.getCommentCount()),
                        liked.contains(post.getId()), post.getStatus(), post.getCreatedAt()))
                .toList();
        return PageResult.of(rows, result.getTotal(), safePage, safeSize);
    }

    public PostDetailVO detail(long postId, long viewerId) {
        CommunityPost post = requirePost(postId);
        boolean mine = post.getUserId().equals(viewerId);
        if (!"ACTIVE".equals(post.getStatus()) && !mine) {
            throw ApiException.notFound("帖子不存在");
        }
        AppUser authorEntity = userMapper.selectById(post.getUserId());
        if (authorEntity == null || (!"ACTIVE".equals(authorEntity.getStatus()) && !mine)) {
            throw ApiException.notFound("帖子不存在");
        }
        AuthorVO author = toAuthor(authorEntity);
        ComponentVO component = null;
        if (post.getComponentId() != null) {
            try {
                component = componentService.get(post.getComponentId(), viewerId);
            } catch (ApiException ignored) {
                component = null;
            }
        }
        RoomBriefVO room = buildRoomBrief(post.getRoomId());
        boolean liked = likeMapper.selectCount(Wrappers.<PostLike>lambdaQuery()
                .eq(PostLike::getPostId, post.getId())
                .eq(PostLike::getUserId, viewerId)) > 0;
        boolean collected = collectMapper.selectCount(Wrappers.<PostCollect>lambdaQuery()
                .eq(PostCollect::getPostId, post.getId())
                .eq(PostCollect::getUserId, viewerId)) > 0;
        return new PostDetailVO(post.getId(), post.getType(), post.getTitle(), post.getCaption(),
                coverUrl(post.getMediaId()), author, intValue(post.getLikeCount()), intValue(post.getCommentCount()),
                intValue(post.getCollectCount()), liked, collected, mine,
                post.getRoomId(), post.getComponentId(), post.getMediaId(), post.getPetId(), post.getSourcePostId(),
                component, room, comments(post.getId()), post.getStatus(), post.getCreatedAt());
    }

    @Transactional
    public PostDetailVO create(long userId, PostCreateRequest request) {
        rateLimiter.check("post:" + userId, 10, Duration.ofDays(1));
        String type = request.type().toUpperCase();
        if ("ROOM".equals(type) && request.roomId() == null) {
            throw ApiException.badRequest("房间帖必须关联房间");
        }
        if ("COMPONENT".equals(type) && request.componentId() == null) {
            throw ApiException.badRequest("组件帖必须关联组件");
        }
        if ("MOMENT".equals(type) && request.mediaId() == null) {
            throw ApiException.badRequest("瞬间帖必须上传照片");
        }
        if (request.mediaId() != null) {
            mediaService.requireOwned(userId, request.mediaId());
        }
        if (request.roomId() != null) {
            Room room = roomMapper.selectById(request.roomId());
            if (room == null || !room.getUserId().equals(userId)) {
                throw ApiException.badRequest("只能引用自己的房间");
            }
            room.setVisibility("PUBLIC");
            room.setUpdatedAt(LocalDateTime.now());
            roomMapper.updateById(room);
        }
        if (request.componentId() != null) {
            PixelComponent component = componentMapper.selectById(request.componentId());
            if (component == null || !component.getAuthorId().equals(userId)) {
                throw ApiException.badRequest("只能发布自己的组件");
            }
            if (!"ACTIVE".equals(component.getStatus())) {
                throw ApiException.badRequest("请先发布组件");
            }
        }
        if (request.petId() != null) {
            Pet pet = petMapper.selectById(request.petId());
            if (pet == null || !pet.getUserId().equals(userId)) {
                throw ApiException.badRequest("宠物不存在");
            }
        }
        if (request.sourcePostId() != null) {
            CommunityPost source = postMapper.selectById(request.sourcePostId());
            if (source == null || !"ACTIVE".equals(source.getStatus())) {
                throw ApiException.badRequest("来源帖子不存在");
            }
        }
        CommunityPost post = new CommunityPost();
        post.setUserId(userId);
        post.setType(type);
        post.setTitle(request.title().trim());
        post.setCaption(request.caption() == null ? null : request.caption().trim());
        post.setRoomId(request.roomId());
        post.setComponentId(request.componentId());
        post.setMediaId(request.mediaId());
        post.setPetId(request.petId());
        post.setSourcePostId(request.sourcePostId());
        post.setStatus("ACTIVE");
        post.setLikeCount(0);
        post.setCommentCount(0);
        post.setCollectCount(0);
        post.setCreatedAt(LocalDateTime.now());
        post.setUpdatedAt(post.getCreatedAt());
        postMapper.insert(post);
        return detail(post.getId(), userId);
    }

    @Transactional
    public void delete(long userId, long postId) {
        CommunityPost post = requirePost(postId);
        if (!post.getUserId().equals(userId)) {
            throw ApiException.forbidden();
        }
        post.setStatus("REMOVED");
        post.setUpdatedAt(LocalDateTime.now());
        postMapper.updateById(post);
    }

    @Transactional
    public void like(long userId, long postId) {
        requireActivePost(postId);
        PostLike like = new PostLike();
        like.setPostId(postId);
        like.setUserId(userId);
        like.setCreatedAt(LocalDateTime.now());
        try {
            likeMapper.insert(like);
        } catch (DuplicateKeyException ignored) {
            return;
        }
        postMapper.update(null, Wrappers.<CommunityPost>lambdaUpdate()
                .eq(CommunityPost::getId, postId)
                .setSql("like_count = like_count + 1"));
    }

    @Transactional
    public void unlike(long userId, long postId) {
        int deleted = likeMapper.delete(Wrappers.<PostLike>lambdaQuery()
                .eq(PostLike::getPostId, postId)
                .eq(PostLike::getUserId, userId));
        if (deleted > 0) {
            postMapper.update(null, Wrappers.<CommunityPost>lambdaUpdate()
                    .eq(CommunityPost::getId, postId)
                    .setSql("like_count = GREATEST(like_count - 1, 0)"));
        }
    }

    public List<CommentVO> comments(long postId) {
        List<PostComment> rows = commentMapper.selectList(Wrappers.<PostComment>lambdaQuery()
                .eq(PostComment::getPostId, postId)
                .eq(PostComment::getStatus, "ACTIVE")
                .orderByAsc(PostComment::getId)
                .last("limit 100"));
        Map<Long, AuthorVO> authors = authorMap(rows.stream().map(PostComment::getUserId).collect(Collectors.toSet()));
        return rows.stream().map(row -> new CommentVO(row.getId(), row.getContent(),
                authors.getOrDefault(row.getUserId(), new AuthorVO(row.getUserId(), "已注销用户", null)),
                false, row.getCreatedAt())).toList();
    }

    @Transactional
    public CommentVO comment(long userId, long postId, CommentCreateRequest request) {
        rateLimiter.check("comment:" + userId, 50, Duration.ofDays(1));
        requireActivePost(postId);
        String content = request.content().trim();
        if (content.isEmpty()) {
            throw ApiException.badRequest("评论不能为空");
        }
        PostComment row = new PostComment();
        row.setPostId(postId);
        row.setUserId(userId);
        row.setContent(content);
        row.setStatus("ACTIVE");
        row.setCreatedAt(LocalDateTime.now());
        commentMapper.insert(row);
        postMapper.update(null, Wrappers.<CommunityPost>lambdaUpdate()
                .eq(CommunityPost::getId, postId)
                .setSql("comment_count = comment_count + 1"));
        AppUser author = userMapper.selectById(userId);
        return new CommentVO(row.getId(), content, toAuthor(author), true, row.getCreatedAt());
    }

    @Transactional
    public void collect(long userId, long postId) {
        requireActivePost(postId);
        PostCollect collect = new PostCollect();
        collect.setPostId(postId);
        collect.setUserId(userId);
        collect.setCreatedAt(LocalDateTime.now());
        try {
            collectMapper.insert(collect);
        } catch (DuplicateKeyException ignored) {
            return;
        }
        postMapper.update(null, Wrappers.<CommunityPost>lambdaUpdate()
                .eq(CommunityPost::getId, postId)
                .setSql("collect_count = collect_count + 1"));
    }

    @Transactional
    public void uncollect(long userId, long postId) {
        int deleted = collectMapper.delete(Wrappers.<PostCollect>lambdaQuery()
                .eq(PostCollect::getPostId, postId)
                .eq(PostCollect::getUserId, userId));
        if (deleted > 0) {
            postMapper.update(null, Wrappers.<CommunityPost>lambdaUpdate()
                    .eq(CommunityPost::getId, postId)
                    .setSql("collect_count = GREATEST(collect_count - 1, 0)"));
        }
    }

    @Transactional
    public void report(long userId, ReportCreateRequest request) {
        rateLimiter.check("report:" + userId, 20, Duration.ofDays(1));
        validateReportTarget(request.targetType(), request.targetId());
        long recent = reportMapper.selectCount(Wrappers.<ContentReport>lambdaQuery()
                .eq(ContentReport::getReporterId, userId)
                .eq(ContentReport::getTargetType, request.targetType())
                .eq(ContentReport::getTargetId, request.targetId())
                .gt(ContentReport::getCreatedAt, LocalDateTime.now().minusHours(24)));
        if (recent > 0) {
            throw ApiException.duplicate("你已经举报过这条内容，请等待处理");
        }
        ContentReport report = new ContentReport();
        report.setReporterId(userId);
        report.setTargetType(request.targetType());
        report.setTargetId(request.targetId());
        report.setReason(request.reason());
        report.setDetail(request.detail());
        report.setStatus("OPEN");
        report.setCreatedAt(LocalDateTime.now());
        reportMapper.insert(report);
    }

    public CommunityPost requirePost(long postId) {
        CommunityPost post = postMapper.selectById(postId);
        if (post == null) {
            throw ApiException.notFound("帖子不存在");
        }
        return post;
    }

    public CommunityPost requireActivePost(long postId) {
        CommunityPost post = requirePost(postId);
        if (!"ACTIVE".equals(post.getStatus())) {
            throw ApiException.notFound("帖子不存在");
        }
        return post;
    }

    public AuthorVO toAuthor(AppUser user) {
        if (user == null) {
            return new AuthorVO(0L, "已注销用户", null);
        }
        return new AuthorVO(user.getId(), user.getNickname(),
                user.getAvatarMediaId() == null ? null : "/media/" + user.getAvatarMediaId());
    }

    public Map<Long, AuthorVO> authorMap(Set<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, AuthorVO> map = new HashMap<>();
        for (AppUser user : userMapper.selectBatchIds(ids)) {
            map.put(user.getId(), toAuthor(user));
        }
        return map;
    }

    private RoomBriefVO buildRoomBrief(Long roomId) {
        if (roomId == null) {
            return null;
        }
        Room room = roomMapper.selectById(roomId);
        if (room == null) {
            return null;
        }
        AppUser owner = userMapper.selectById(room.getUserId());
        return new RoomBriefVO(room.getId(), room.getName(), room.getUserId(),
                owner == null ? "未知用户" : owner.getNickname(),
                room.getWallStyle(), room.getFloorStyle(), room.getVersion());
    }

    private Set<Long> likedPostIds(long userId, List<Long> postIds) {
        if (postIds.isEmpty()) {
            return Set.of();
        }
        return likeMapper.selectList(Wrappers.<PostLike>lambdaQuery()
                        .eq(PostLike::getUserId, userId)
                        .in(PostLike::getPostId, postIds))
                .stream().map(PostLike::getPostId).collect(Collectors.toCollection(HashSet::new));
    }

    private void validateReportTarget(String targetType, Long targetId) {
        switch (targetType) {
            case "POST" -> requirePost(targetId);
            case "COMPONENT" -> {
                PixelComponent component = componentMapper.selectById(targetId);
                if (component == null) {
                    throw ApiException.notFound("组件不存在");
                }
            }
            case "USER" -> {
                AppUser user = userMapper.selectById(targetId);
                if (user == null) {
                    throw ApiException.notFound("用户不存在");
                }
            }
            default -> throw ApiException.badRequest("举报目标类型不合法");
        }
    }

    private String coverUrl(Long mediaId) {
        return mediaId == null ? null : "/media/" + mediaId;
    }

    private int intValue(Integer value) {
        return value == null ? 0 : value;
    }
}
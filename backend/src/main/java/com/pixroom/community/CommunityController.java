package com.pixroom.community;

import com.pixroom.common.api.PageResult;
import com.pixroom.common.api.Result;
import com.pixroom.community.dto.CommentCreateRequest;
import com.pixroom.community.dto.PostCreateRequest;
import com.pixroom.community.dto.ReportCreateRequest;
import com.pixroom.community.vo.CommentVO;
import com.pixroom.community.vo.FeedVO;
import com.pixroom.community.vo.PostDetailVO;
import com.pixroom.community.vo.PostSummaryVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api")
public class CommunityController {

    private final PostService postService;

    public CommunityController(PostService postService) {
        this.postService = postService;
    }

    @GetMapping("/feed")
    public Result<FeedVO> feed(@RequestAttribute("userId") Long userId,
                               @RequestParam(defaultValue = "ALL") String type,
                               @RequestParam(required = false) Long cursor,
                               @RequestParam(defaultValue = "20") int limit) {
        return Result.ok(postService.feed(type, cursor, limit, userId));
    }

    @GetMapping("/me/posts")
    public Result<PageResult<PostSummaryVO>> myPosts(@RequestAttribute("userId") Long userId,
                                                     @RequestParam(defaultValue = "ALL") String type,
                                                     @RequestParam(defaultValue = "1") int page,
                                                     @RequestParam(defaultValue = "20") int pageSize) {
        return Result.ok(postService.myPosts(userId, type, page, pageSize));
    }

    @GetMapping("/posts/{id}")
    public Result<PostDetailVO> detail(@RequestAttribute("userId") Long userId, @PathVariable("id") Long id) {
        return Result.ok(postService.detail(id, userId));
    }

    @PostMapping("/posts")
    public Result<PostDetailVO> create(@RequestAttribute("userId") Long userId,
                                       @Valid @RequestBody PostCreateRequest request) {
        return Result.ok(postService.create(userId, request));
    }

    @DeleteMapping("/posts/{id}")
    public Result<Void> delete(@RequestAttribute("userId") Long userId, @PathVariable("id") Long id) {
        postService.delete(userId, id);
        return Result.ok();
    }

    @PostMapping("/posts/{id}/like")
    public Result<Void> like(@RequestAttribute("userId") Long userId, @PathVariable("id") Long id) {
        postService.like(userId, id);
        return Result.ok();
    }

    @DeleteMapping("/posts/{id}/like")
    public Result<Void> unlike(@RequestAttribute("userId") Long userId, @PathVariable("id") Long id) {
        postService.unlike(userId, id);
        return Result.ok();
    }

    @GetMapping("/posts/{id}/comments")
    public Result<List<CommentVO>> comments(@PathVariable("id") Long id) {
        return Result.ok(postService.comments(id));
    }

    @PostMapping("/posts/{id}/comments")
    public Result<CommentVO> comment(@RequestAttribute("userId") Long userId,
                                     @PathVariable("id") Long id,
                                     @Valid @RequestBody CommentCreateRequest request) {
        return Result.ok(postService.comment(userId, id, request));
    }

    @PostMapping("/posts/{id}/collect")
    public Result<Void> collect(@RequestAttribute("userId") Long userId, @PathVariable("id") Long id) {
        postService.collect(userId, id);
        return Result.ok();
    }

    @DeleteMapping("/posts/{id}/collect")
    public Result<Void> uncollect(@RequestAttribute("userId") Long userId, @PathVariable("id") Long id) {
        postService.uncollect(userId, id);
        return Result.ok();
    }

    @PostMapping("/reports")
    public Result<Void> report(@RequestAttribute("userId") Long userId,
                               @Valid @RequestBody ReportCreateRequest request) {
        postService.report(userId, request);
        return Result.ok();
    }
}
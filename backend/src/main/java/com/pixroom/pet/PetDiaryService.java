package com.pixroom.pet;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.pixroom.common.exception.ApiException;
import com.pixroom.community.entity.CommunityPost;
import com.pixroom.community.mapper.CommunityPostMapper;
import com.pixroom.media.entity.MediaAsset;
import com.pixroom.media.mapper.MediaAssetMapper;
import com.pixroom.pet.dto.DiaryCreateRequest;
import com.pixroom.pet.entity.Pet;
import com.pixroom.pet.entity.PetDiary;
import com.pixroom.pet.mapper.PetDiaryMapper;
import com.pixroom.pet.vo.DiaryVO;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class PetDiaryService {

    private final PetDiaryMapper diaryMapper;
    private final PetService petService;
    private final CommunityPostMapper postMapper;
    private final MediaAssetMapper mediaMapper;

    public PetDiaryService(PetDiaryMapper diaryMapper, PetService petService,
                           CommunityPostMapper postMapper, MediaAssetMapper mediaMapper) {
        this.diaryMapper = diaryMapper;
        this.petService = petService;
        this.postMapper = postMapper;
        this.mediaMapper = mediaMapper;
    }

    public List<DiaryVO> list(long userId, int limit) {
        int safeLimit = Math.min(100, Math.max(1, limit));
        List<PetDiary> rows = diaryMapper.selectList(Wrappers.<PetDiary>lambdaQuery()
                .eq(PetDiary::getUserId, userId)
                .orderByDesc(PetDiary::getDiaryDate)
                .orderByDesc(PetDiary::getId)
                .last("limit " + safeLimit));
        return rows.stream().map(this::toVO).toList();
    }

    @Transactional
    public DiaryVO create(long userId, DiaryCreateRequest request) {
        return save(userId, new PetDiary(), request, false);
    }

    @Transactional
    public DiaryVO createDraft(long userId, DiaryCreateRequest request) {
        return save(userId, new PetDiary(), request, true);
    }

    @Transactional
    public DiaryVO updateDraft(long userId, long id, DiaryCreateRequest request) {
        PetDiary diary = diaryMapper.selectById(id);
        if (diary == null || !diary.getUserId().equals(userId) || !Boolean.TRUE.equals(diary.getDraft())) {
            throw ApiException.notFound("日记草稿不存在");
        }
        return save(userId, diary, request, true);
    }

    /** 草稿转正：活动生成的草稿确认后才正式出现在日记时间线。 */
    @Transactional
    public DiaryVO publish(long userId, long id) {
        PetDiary diary = diaryMapper.selectById(id);
        // 已经转正过的日记再点一次「确认成日记」按幂等处理，避免前端重试/双击报错。
        if (diary != null && diary.getUserId().equals(userId) && !Boolean.TRUE.equals(diary.getDraft())) {
            return toVO(diary);
        }
        if (diary == null || !diary.getUserId().equals(userId) || !Boolean.TRUE.equals(diary.getDraft())) {
            throw ApiException.notFound("日记草稿不存在");
        }
        LocalDateTime now = LocalDateTime.now();
        int updated = diaryMapper.update(null, Wrappers.<PetDiary>lambdaUpdate()
                .eq(PetDiary::getId, id)
                .eq(PetDiary::getUserId, userId)
                .eq(PetDiary::getDraft, true)
                .set(PetDiary::getDraft, false)
                .set(PetDiary::getUpdatedAt, now));
        if (updated == 0) throw ApiException.notFound("日记草稿不存在");
        diary.setDraft(false);
        diary.setUpdatedAt(now);
        return toVO(diary);
    }

    private DiaryVO save(long userId, PetDiary diary, DiaryCreateRequest request, boolean draft) {
        Pet pet = petService.requireOwned(userId);
        String content = request.content() == null ? "" : request.content().trim();
        if (content.isEmpty()) {
            throw ApiException.badRequest("写点什么吧");
        }
        if (request.postId() != null) {
            CommunityPost post = postMapper.selectById(request.postId());
            if (post == null || !post.getUserId().equals(userId) || !"ACTIVE".equals(post.getStatus())) {
                throw ApiException.badRequest("只能放入自己的有效瞬间");
            }
        }
        if (request.mediaId() != null) {
            MediaAsset media = mediaMapper.selectById(request.mediaId());
            if (media == null || !media.getOwnerId().equals(userId) || !"ACTIVE".equals(media.getStatus())) {
                throw ApiException.badRequest("照片不存在或不属于当前用户");
            }
        }
        LocalDateTime now = LocalDateTime.now();
        diary.setUserId(userId);
        diary.setPetId(pet.getId());
        diary.setTitle(request.title() == null || request.title().isBlank() ? null : request.title().trim());
        diary.setContent(content);
        diary.setMood(request.mood());
        diary.setDiaryDate(request.diaryDate() == null ? LocalDate.now() : request.diaryDate());
        diary.setMediaId(request.mediaId());
        diary.setPostId(request.postId());
        diary.setDraft(draft);
        diary.setUpdatedAt(now);
        if (diary.getId() == null) {
            diary.setCreatedAt(now);
            diaryMapper.insert(diary);
        } else {
            diaryMapper.update(null, Wrappers.<PetDiary>lambdaUpdate()
                    .eq(PetDiary::getId, diary.getId())
                    .eq(PetDiary::getUserId, userId)
                    .set(PetDiary::getTitle, diary.getTitle())
                    .set(PetDiary::getContent, diary.getContent())
                    .set(PetDiary::getMood, diary.getMood())
                    .set(PetDiary::getDiaryDate, diary.getDiaryDate())
                    .set(PetDiary::getUpdatedAt, diary.getUpdatedAt())
                    .set(PetDiary::getMediaId, diary.getMediaId())
                    .set(PetDiary::getPostId, diary.getPostId()));
        }
        return toVO(diary);
    }

    @Transactional
    public void delete(long userId, long diaryId) {
        PetDiary diary = diaryMapper.selectById(diaryId);
        if (diary == null || !diary.getUserId().equals(userId)) {
            throw ApiException.notFound("日记不存在");
        }
        diaryMapper.deleteById(diaryId);
    }

    private DiaryVO toVO(PetDiary diary) {
        String postTitle = null;
        Long coverMediaId = diary.getMediaId();
        if (diary.getPostId() != null) {
            CommunityPost post = postMapper.selectById(diary.getPostId());
            if (post != null) {
                postTitle = post.getTitle();
                if (coverMediaId == null) {
                    coverMediaId = post.getMediaId();
                }
            }
        }
        String coverUrl = coverMediaId == null ? null : "/media/" + coverMediaId;
        return new DiaryVO(diary.getId(), diary.getTitle(), diary.getContent(), diary.getMood(),
                diary.getDiaryDate(), diary.getMediaId(), diary.getPostId(), coverUrl, postTitle,
                diary.getCreatedAt(), Boolean.TRUE.equals(diary.getDraft()));
    }
}

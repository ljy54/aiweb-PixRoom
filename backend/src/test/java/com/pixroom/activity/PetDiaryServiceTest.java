package com.pixroom.activity;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.pixroom.common.exception.ApiException;
import com.pixroom.community.mapper.CommunityPostMapper;
import com.pixroom.media.mapper.MediaAssetMapper;
import com.pixroom.pet.PetDiaryService;
import com.pixroom.pet.PetService;
import com.pixroom.pet.dto.DiaryCreateRequest;
import com.pixroom.pet.entity.Pet;
import com.pixroom.pet.entity.PetDiary;
import com.pixroom.pet.mapper.PetDiaryMapper;
import com.pixroom.pet.vo.DiaryVO;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 日记草稿：创建/编辑保持 draft，publish 才转正，越权/非草稿都是 40401。 */
class PetDiaryServiceTest {

    private static final long USER = 7L;
    private static final long OTHER_USER = 8L;

    static {
        // LambdaUpdateWrapper 需要实体元数据；纯 Mockito 测试不启动 MyBatis，这里手动初始化。
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), PetDiary.class);
    }

    private final PetDiaryMapper diaryMapper = mock(PetDiaryMapper.class);
    private final PetService pets = mock(PetService.class);
    private final CommunityPostMapper posts = mock(CommunityPostMapper.class);
    private final MediaAssetMapper media = mock(MediaAssetMapper.class);
    private PetDiaryService service;

    @BeforeEach
    void setUp() {
        service = new PetDiaryService(diaryMapper, pets, posts, media);
        Pet pet = new Pet();
        pet.setId(9L);
        pet.setUserId(USER);
        pet.setName("小鲸");
        when(pets.requireOwned(USER)).thenReturn(pet);
    }

    @Test
    void createDraftStaysDraftAndOwnedByUser() {
        when(diaryMapper.insert(any(PetDiary.class))).thenAnswer(invocation -> {
            PetDiary inserted = invocation.getArgument(0);
            inserted.setId(11L);
            return 1;
        });

        DiaryVO vo = service.createDraft(USER, request("一起听歌的晚上", "今天和主人一起听歌。"));

        assertThat(vo.draft()).isTrue();
        ArgumentCaptor<PetDiary> captor = ArgumentCaptor.forClass(PetDiary.class);
        verify(diaryMapper).insert(captor.capture());
        assertThat(captor.getValue().getDraft()).isTrue();
        assertThat(captor.getValue().getUserId()).isEqualTo(USER);
        assertThat(captor.getValue().getPetId()).isEqualTo(9L);
    }

    @Test
    void updateDraftKeepsDraftAndAppliesContent() {
        when(diaryMapper.selectById(11L)).thenReturn(diary(11L, USER, true));
        when(diaryMapper.update(isNull(), any())).thenReturn(1);

        DiaryVO vo = service.updateDraft(USER, 11L, request("改过的标题", "改过的内容"));

        assertThat(vo.draft()).isTrue();
        assertThat(vo.title()).isEqualTo("改过的标题");
        assertThat(vo.content()).isEqualTo("改过的内容");
        verify(diaryMapper).update(isNull(), any());
    }

    @Test
    void updateNonDraftReturns40401() {
        when(diaryMapper.selectById(11L)).thenReturn(diary(11L, USER, false));

        ApiException error = catchThrowableOfType(
                () -> service.updateDraft(USER, 11L, request("标题", "内容")), ApiException.class);

        assertThat(error.getCode()).isEqualTo(40401);
        verify(diaryMapper, never()).update(any(), any());
    }

    @Test
    void publishTurnsDraftIntoPublishedDiary() {
        when(diaryMapper.selectById(11L)).thenReturn(diary(11L, USER, true));
        when(diaryMapper.update(isNull(), any())).thenReturn(1);

        DiaryVO vo = service.publish(USER, 11L);

        assertThat(vo.draft()).isFalse();
        verify(diaryMapper).update(isNull(), any());
    }

    @Test
    void publishRejectsOtherUsersDiaryWith40401() {
        when(diaryMapper.selectById(11L)).thenReturn(diary(11L, OTHER_USER, true));

        ApiException error = catchThrowableOfType(() -> service.publish(USER, 11L), ApiException.class);

        assertThat(error.getCode()).isEqualTo(40401);
        verify(diaryMapper, never()).update(any(), any());
    }

    @Test
    void publishNonDraftIsIdempotentAndMissingReturns40401() {
        when(diaryMapper.selectById(11L)).thenReturn(diary(11L, USER, false));
        DiaryVO alreadyPublished = service.publish(USER, 11L);
        when(diaryMapper.selectById(12L)).thenReturn(null);
        ApiException missing = catchThrowableOfType(() -> service.publish(USER, 12L), ApiException.class);

        assertThat(alreadyPublished.draft()).isFalse();
        assertThat(missing.getCode()).isEqualTo(40401);
        verify(diaryMapper, never()).update(any(), any());
    }

    private static DiaryCreateRequest request(String title, String content) {
        return new DiaryCreateRequest(title, content, "CALM", LocalDate.of(2026, 11, 7), null, null);
    }

    private static PetDiary diary(long id, long userId, boolean draft) {
        PetDiary diary = new PetDiary();
        diary.setId(id);
        diary.setUserId(userId);
        diary.setPetId(9L);
        diary.setTitle("一起听歌");
        diary.setContent("今天和主人一起听歌。");
        diary.setMood("CALM");
        diary.setDiaryDate(LocalDate.of(2026, 11, 7));
        diary.setDraft(draft);
        return diary;
    }
}

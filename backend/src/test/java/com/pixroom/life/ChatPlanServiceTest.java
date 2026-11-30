package com.pixroom.life;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ChatPlanServiceTest {

    private static LifeRepository.Runtime runtime(boolean enabled) {
        return new LifeRepository.Runtime(3L, enabled, 1L, 0L, null, null, null, null,
                0L, 24, "NORMAL", null, null, 0L, 0L);
    }

    private static ChatPlanService service(LifePlanStore store, LifeRepository repository) {
        return new ChatPlanService(mock(LifeContextBuilder.class),
                new PlanValidator(LifeTestSupport.props()), store, LifeTestSupport.props(), repository);
    }

    @Test
    void ordinarySpeechNeverCreatesAPlan() throws Exception {
        var store = mock(LifePlanStore.class);
        var result = service(store, mock(LifeRepository.class)).accept(3,
                LifeTestSupport.context(1), "{\"speech\":\"今天想和你聊聊天。\",\"proposedPlan\":null}");
        assertThat(result.planId()).isNull();
        verifyNoInteractions(store);
    }

    @Test
    void rejectedPlanDoesNotLeakPromise() throws Exception {
        var store = mock(LifePlanStore.class);
        var reply = service(store, mock(LifeRepository.class)).accept(3, LifeTestSupport.context(1),
                "{\"speech\":\"我已经去了月球\",\"proposedPlan\":{\"schemaVersion\":1,"
                        + "\"thought\":{\"text\":\"去月球\",\"kind\":\"INTENTION\"},\"goal\":\"去月球\","
                        + "\"steps\":[{\"type\":\"TRAVEL\",\"scene\":\"MOON\"}]}}");
        assertThat(reply.speech()).isNull();
        assertThat(reply.rejection()).isNotBlank();
        verifyNoInteractions(store);
    }

    @Test
    void malformedEnvelopeCannotBecomeOfflineSpeech() {
        assertThatThrownBy(() -> service(mock(LifePlanStore.class), mock(LifeRepository.class))
                .accept(3, LifeTestSupport.context(1), "我已经回家了"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void extraEnvelopeFieldIsStillRejected() {
        assertThatThrownBy(() -> service(mock(LifePlanStore.class), mock(LifeRepository.class))
                .accept(3, LifeTestSupport.context(1),
                        "{\"speech\":\"好呀\",\"proposedPlan\":null,\"action\":\"TRAVEL\"}"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void acceptedPlanKeepsValidatedSpeech() throws Exception {
        var store = mock(LifePlanStore.class);
        when(store.accept(eq(3L), any(), any(), eq(true)))
                .thenReturn(new LifePlanStore.Accepted(77L, 9L, "安静等一会儿。", "INTENTION"));
        var reply = service(store, mock(LifeRepository.class)).accept(3, LifeTestSupport.context(1),
                "{\"speech\":\"我在这儿安静等你。\",\"proposedPlan\":{\"schemaVersion\":1,"
                        + "\"thought\":{\"text\":\"安静等一会儿。\",\"kind\":\"INTENTION\"},\"goal\":\"等你\","
                        + "\"steps\":[{\"type\":\"WAIT\",\"waitSeconds\":60}]}}");
        assertThat(reply.planId()).isEqualTo(9L);
        assertThat(reply.speech()).isEqualTo("我在这儿安静等你。");
        verify(store).accept(eq(3L), any(), any(), eq(true));
    }

    @Test
    void pausedUsersKeepPlainChatAndNeverProposePlans() {
        var repository = mock(LifeRepository.class);
        var contexts = mock(LifeContextBuilder.class);
        var subject = new ChatPlanService(contexts, mock(PlanValidator.class), mock(LifePlanStore.class),
                LifeTestSupport.props(), repository);

        when(repository.findRuntime(3L)).thenReturn(runtime(false));
        assertThat(subject.context(3L)).isNull();
        verifyNoInteractions(contexts);

        when(repository.findRuntime(3L)).thenReturn(runtime(true));
        var expected = LifeTestSupport.context(1);
        when(contexts.buildForChatPlanning(3L)).thenReturn(expected);
        assertThat(subject.context(3L)).isSameAs(expected);
    }
}

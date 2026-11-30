package com.pixroom.life;

import com.pixroom.world.WorldService;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class LifeSchedulerTest {
    @Test void slowModelsDoNotBlockWorldAdvance() throws Exception {
        var repository = mock(LifeRepository.class);
        var coordinator = mock(LifeCoordinator.class);
        when(repository.dueUserIds(anyLong(), anyInt())).thenReturn(List.of(1L, 2L, 3L));
        var started = new CountDownLatch(2);
        var release = new CountDownLatch(1);
        doAnswer(call -> { started.countDown(); release.await(3, TimeUnit.SECONDS); return null; })
                .when(coordinator).process(anyLong());
        var scheduler = new LifeScheduler(LifeTestSupport.props(), repository, coordinator, mock(WorldService.class));
        try {
            scheduler.tick();
            assertThat(started.await(1, TimeUnit.SECONDS)).isTrue();
            verify(coordinator).advance(3L);
            scheduler.tick();
            verify(coordinator, times(2)).advance(3L);
            verify(coordinator, atMostOnce()).process(1L);
        } finally { release.countDown(); scheduler.close(); }
    }
}

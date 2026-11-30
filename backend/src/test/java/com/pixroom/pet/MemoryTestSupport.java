package com.pixroom.pet;

import com.pixroom.life.DailyReflectionStore;
import java.time.Clock;
import java.util.Collection;
import java.util.HashSet;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public final class MemoryTestSupport {
    private MemoryTestSupport() {}

    public static MemoryPolicy policy(Clock clock) {
        return new MemoryPolicy(clock, 5, 14, 30, 7);
    }

    public static MemorySources passingSources() {
        MemorySources sources = mock(MemorySources.class);
        when(sources.allowed(anyLong(), any())).thenReturn(true);
        when(sources.filterEvents(anyLong(), anyList())).thenAnswer(call -> call.getArgument(1));
        when(sources.allowedEvents(anyLong(), any())).thenAnswer(call -> new HashSet<>((Collection<?>) call.getArgument(1)));
        return sources;
    }

    public static DailyReflectionStore emptyReflections() {
        var store = mock(DailyReflectionStore.class);
        when(store.context(anyLong())).thenReturn(DailyReflectionStore.Context.empty());
        return store;
    }
}

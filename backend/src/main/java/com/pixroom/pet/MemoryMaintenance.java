package com.pixroom.pet;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class MemoryMaintenance {
    private static final Logger log = LoggerFactory.getLogger(MemoryMaintenance.class);
    private final PetMemoryService memories;
    private final MemoryPolicy policy;
    private final boolean purgeEnabled;

    public MemoryMaintenance(PetMemoryService memories, MemoryPolicy policy,
                             @Value("${pixroom.memory.purge-enabled:false}") boolean purgeEnabled) {
        this.memories = memories;
        this.policy = policy;
        this.purgeEnabled = purgeEnabled;
    }

    @Scheduled(initialDelayString = "${pixroom.memory.maintenance-ms:60000}",
               fixedDelayString = "${pixroom.memory.maintenance-ms:60000}")
    public void run() {
        batch(false, true);
        batch(true, purgeEnabled);
    }

    private void batch(boolean purge, boolean execute) {
        var rows = memories.due(policy.now(), purge);
        if (rows.isEmpty()) return;
        int changed = 0;
        if (execute) {
            for (var row : rows) {
                try {
                    if (memories.maintain(row.getUserId(), row.getId(), purge)) changed++;
                } catch (RuntimeException error) {
                    log.warn("Memory maintenance will retry userId={} memoryId={} error={}",
                            row.getUserId(), row.getId(), error.getClass().getSimpleName());
                }
            }
        }
        log.info("Memory maintenance purge={} execute={} candidates={} changed={}", purge, execute, rows.size(), changed);
    }
}

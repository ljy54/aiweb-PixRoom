package com.pixroom.life;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

class LifeRepositoryActivityLevelTest {

    @Test
    void newRuntimeDefaultsToNormalAndLevelIsPersisted() {
        JdbcTemplate jdbc = LifeTestSupport.h2("repo-activity-level");
        LifeRepository repository = new LifeRepository(jdbc);
        long now = 1_793_848_838_703L;

        repository.ensureRuntime(7L, now);
        assertThat(repository.findRuntime(7L).activityLevel()).isEqualTo("NORMAL");

        repository.setActivityLevel(7L, "QUIET", now + 1_000);
        assertThat(repository.findRuntime(7L).activityLevel()).isEqualTo("QUIET");
    }
}

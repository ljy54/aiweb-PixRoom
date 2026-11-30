package com.pixroom.life;

import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LifeActivityLevelTest {

    @Test
    void levelsCarryTheSpecifiedRhythm() {
        assertThat(LifeActivityLevel.QUIET.planningMinIntervalSeconds()).isEqualTo(600);
        assertThat(LifeActivityLevel.QUIET.offlinePlanningIntervalMinutes()).isEqualTo(120);
        assertThat(LifeActivityLevel.QUIET.dailyPlanningLimit()).isEqualTo(12);
        assertThat(LifeActivityLevel.NORMAL.planningMinIntervalSeconds()).isEqualTo(120);
        assertThat(LifeActivityLevel.NORMAL.offlinePlanningIntervalMinutes()).isEqualTo(45);
        assertThat(LifeActivityLevel.NORMAL.dailyPlanningLimit()).isEqualTo(40);
        assertThat(LifeActivityLevel.LIVELY.planningMinIntervalSeconds()).isEqualTo(60);
        assertThat(LifeActivityLevel.LIVELY.offlinePlanningIntervalMinutes()).isEqualTo(20);
        assertThat(LifeActivityLevel.LIVELY.dailyPlanningLimit()).isEqualTo(80);

        assertThat(LifeActivityLevel.QUIET.planningMinIntervalMs()).isEqualTo(600_000L);
        assertThat(LifeActivityLevel.QUIET.offlinePlanningIntervalMs()).isEqualTo(7_200_000L);
    }

    @Test
    void missingOrUnknownCodeFallsBackToNormal() {
        assertThat(LifeActivityLevel.from(null)).isEqualTo(LifeActivityLevel.NORMAL);
        assertThat(LifeActivityLevel.from(" ")).isEqualTo(LifeActivityLevel.NORMAL);
        assertThat(LifeActivityLevel.from("turbo")).isEqualTo(LifeActivityLevel.NORMAL);
        assertThat(LifeActivityLevel.from(" lively ")).isEqualTo(LifeActivityLevel.LIVELY);
    }

    @Test
    void settingsRequestBindsActivityLevelAndRejectsUnknownValues() throws Exception {
        ObjectMapper mapper = new ObjectMapper();

        LifeController.SettingsRequest request = mapper.readValue(
                "{\"enabled\":true,\"activityLevel\":\"LIVELY\"}", LifeController.SettingsRequest.class);
        assertThat(request.activityLevel()).isEqualTo(LifeActivityLevel.LIVELY);

        LifeController.SettingsRequest levelOnly = mapper.readValue(
                "{\"activityLevel\":\"QUIET\"}", LifeController.SettingsRequest.class);
        assertThat(levelOnly.enabled()).isNull();
        assertThat(levelOnly.activityLevel()).isEqualTo(LifeActivityLevel.QUIET);

        assertThatThrownBy(() -> mapper.readValue(
                "{\"enabled\":true,\"activityLevel\":\"TURBO\"}", LifeController.SettingsRequest.class))
                .isInstanceOf(JsonMappingException.class);
    }
}

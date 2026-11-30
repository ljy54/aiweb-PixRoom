package com.pixroom.life;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PlanValidatorTest {

    private final ObjectMapper json = new ObjectMapper();
    private final PlanValidator validator = new PlanValidator(LifeTestSupport.props());
    private final LifeContextBuilder.BuiltContext context = LifeTestSupport.context(7);

    private PlanValidator.Result validate(String raw) throws Exception {
        return validator.validate(json.readTree(raw), context);
    }

    @Test
    void acceptsTravelPlusSpecificFurnitureActivityWithEvidence() throws Exception {
        PlanValidator.Result result = validate("""
                {"schemaVersion":1,
                 "thought":{"text":"想回去看看那盏新灯。","kind":"INTENTION"},
                 "evidenceEventIds":[321],"evidenceMemoryIds":[18],
                 "goal":"看看新摆的灯",
                 "steps":[
                   {"type":"TRAVEL","scene":"HOME"},
                   {"type":"ACTIVITY","activity":"EXPLORE","targetPlacementId":"room:67"}],
                 "share":false}
                """);
        assertThat(result.ok()).isTrue();
        assertThat(result.plan().thoughtKind()).isEqualTo("INTENTION");
        assertThat(result.plan().steps()).hasSize(2);
        assertThat(result.plan().steps().get(1).targetPlacementId()).isEqualTo("room:67");
        assertThat(result.plan().evidenceEventIds()).containsExactly(321L);
        assertThat(result.plan().evidenceMemoryIds()).containsExactly(18L);
    }

    @Test
    void reflectionHasNoActionAndWaitStaysWithinBounds() throws Exception {
        PlanValidator.Result reflection = validate("""
                {"schemaVersion":1,"thought":{"text":"海风有点凉。","kind":"REFLECTION"},
                 "evidenceEventIds":[320],"evidenceMemoryIds":[],"steps":[],"share":false}
                """);
        assertThat(reflection.ok()).isTrue();
        assertThat(reflection.plan().reflection()).isTrue();

        PlanValidator.Result wait = validate("""
                {"schemaVersion":1,"thought":{"text":"想在这儿再坐一会儿。","kind":"INTENTION"},
                 "goal":"安静待着","steps":[{"type":"WAIT","waitSeconds":120}],"share":false}
                """);
        assertThat(wait.ok()).isTrue();
        assertThat(wait.plan().steps().get(0).waitSeconds()).isEqualTo(120);
    }

    @Test
    void acceptsActivityThenWaitBecauseUserAskedToStayAWhile() throws Exception {
        PlanValidator.Result result = validate("""
                {"schemaVersion":1,"thought":{"text":"找到灯以后想多待一会儿。","kind":"INTENTION"},
                 "evidenceEventIds":[321],"evidenceMemoryIds":[18],
                 "goal":"在灯旁边待一会儿",
                 "steps":[{"type":"TRAVEL","scene":"HOME"},
                          {"type":"ACTIVITY","activity":"EXPLORE","targetPlacementId":"room:67"},
                          {"type":"WAIT","waitSeconds":300}],
                 "share":false}
                """);
        assertThat(result.ok()).isTrue();
        assertThat(result.plan().steps()).hasSize(3);
        assertThat(result.plan().steps().get(2).type()).isEqualTo("WAIT");
    }

    @Test
    void normalizesFlattenedThoughtFromModelThenStillValidatesEverythingElse() throws Exception {
        PlanValidator.Result result = validate("""
                {"schemaVersion":1,"thought":"在屋里找找那盏新灯。","kind":"INTENTION",
                 "evidenceEventIds":[321],"evidenceMemoryIds":[18],
                 "goal":"找到新灯并在旁边坐一会儿",
                 "steps":[{"type":"TRAVEL","scene":"HOME"},
                          {"type":"ACTIVITY","activity":"EXPLORE"},
                          {"type":"WAIT","waitSeconds":420}],
                 "share":false}
                """);
        assertThat(result.ok()).isTrue();
        assertThat(result.plan().thoughtText()).isEqualTo("在屋里找找那盏新灯。");
        assertThat(result.plan().thoughtKind()).isEqualTo("INTENTION");
        assertThat(result.plan().steps()).hasSize(3);
    }

    @Test
    void sameSceneTravelIsDroppedAsANoOpInsteadOfFailingTheWholePlan() throws Exception {
        PlanValidator.Result plan = validate("""
                {"schemaVersion":1,"thought":{"text":"已经在这里了。","kind":"INTENTION"},
                 "goal":"就地休息","steps":[{"type":"TRAVEL","scene":"BEACH"},
                          {"type":"ACTIVITY","activity":"REST"}]}
                """);
        assertThat(plan.ok()).isTrue();
        assertThat(plan.plan().steps()).hasSize(1);
        assertThat(plan.plan().steps().get(0).type()).isEqualTo("ACTIVITY");
        assertThat(plan.plan().steps().get(0).scene()).isEqualTo("BEACH");

        PlanValidator.Result onlyTravel = validate("""
                {"schemaVersion":1,"thought":{"text":"就在这儿。","kind":"INTENTION"},
                 "goal":"待着","steps":[{"type":"TRAVEL","scene":"BEACH"}]}
                """);
        assertThat(onlyTravel.failureCode()).isEqualTo("STEP_EMPTY");
    }

    @Test
    void rejectsUnknownFieldsAndUnsupportedShare() throws Exception {
        assertThat(validate("""
                {"schemaVersion":1,"thought":{"text":"想回去。","kind":"INTENTION"},
                 "goal":"回家","steps":[{"type":"TRAVEL","scene":"HOME"}],"share":false,"extra":1}
                """).failureCode()).isEqualTo("UNKNOWN_FIELD");
        assertThat(validate("""
                {"schemaVersion":1,"thought":{"text":"想分享。","kind":"INTENTION"},
                 "goal":"分享","steps":[{"type":"TRAVEL","scene":"HOME"}],"share":true}
                """).failureCode()).isEqualTo("UNSUPPORTED");
    }

    @Test
    void rejectsUnknownActionSceneAndFakeTarget() throws Exception {
        assertThat(validate("""
                {"schemaVersion":1,"thought":{"text":"想飞。","kind":"INTENTION"},
                 "goal":"飞走","steps":[{"type":"FLY","scene":"HOME"}]}
                """).failureCode()).isEqualTo("STEP");
        assertThat(validate("""
                {"schemaVersion":1,"thought":{"text":"想回家。","kind":"INTENTION"},
                 "goal":"回家","steps":[{"type":"TRAVEL","scene":"MOON"}]}
                """).failureCode()).isEqualTo("STEP");
        assertThat(validate("""
                {"schemaVersion":1,"thought":{"text":"想看别人的灯。","kind":"INTENTION"},
                 "goal":"看灯","steps":[{"type":"TRAVEL","scene":"HOME"},
                   {"type":"ACTIVITY","activity":"EXPLORE","targetPlacementId":"room:999"}]}
                """).failureCode()).isEqualTo("STEP");
        assertThat(validate("""
                {"schemaVersion":1,"thought":{"text":"想看星星。","kind":"INTENTION"},
                 "goal":"看星星","steps":[{"type":"TRAVEL","scene":"HOME"},
                   {"type":"ACTIVITY","activity":"STARGAZE"}]}
                """).failureCode()).isEqualTo("STEP");
    }

    @Test
    void rejectsEvidenceThatWasNotInThisContext() throws Exception {
        assertThat(validate("""
                {"schemaVersion":1,"thought":{"text":"想起一件事。","kind":"REFLECTION"},
                 "evidenceEventIds":[999],"evidenceMemoryIds":[],"steps":[]}
                """).failureCode()).isEqualTo("EVIDENCE_EVENT");
        assertThat(validate("""
                {"schemaVersion":1,"thought":{"text":"想起一件事。","kind":"REFLECTION"},
                 "evidenceEventIds":[],"evidenceMemoryIds":[999],"steps":[]}
                """).failureCode()).isEqualTo("EVIDENCE_MEMORY");
    }

    @Test
    void rejectsMalformedIntentionsAndTooManySteps() throws Exception {
        assertThat(validate("""
                {"schemaVersion":1,"thought":{"text":"只想。","kind":"INTENTION"},
                 "goal":"走走","steps":[]}
                """).failureCode()).isEqualTo("STEP_EMPTY");
        assertThat(validate("""
                {"schemaVersion":1,"thought":{"text":"想很多事。","kind":"REFLECTION"},
                 "steps":[{"type":"WAIT","waitSeconds":60}]}
                """).failureCode()).isEqualTo("REFLECTION_STEPS");
        assertThat(validate("""
                {"schemaVersion":1,"thought":{"text":"想再做一件事。","kind":"INTENTION"},"goal":"再做一件",
                 "steps":[{"type":"TRAVEL","scene":"HOME"},
                          {"type":"ACTIVITY","activity":"EXPLORE","targetPlacementId":"room:67"},
                          {"type":"ACTIVITY","activity":"EXPLORE","targetPlacementId":"room:67"}]}
                """).failureCode()).isEqualTo("STEP");
        assertThat(validate("""
                {"schemaVersion":1,"thought":{"text":"想待着。","kind":"INTENTION"},"goal":"待着",
                 "steps":[{"type":"WAIT","waitSeconds":1000}]}
                """).failureCode()).isEqualTo("STEP");
    }

    @Test
    void modelCanChooseOnlyRealGardenCreationCandidates() throws Exception {
        var creationContext = LifeTestSupport.contextWithCreation(7);
        PlanValidator.Result decorate = validator.validate(json.readTree("""
                {"schemaVersion":1,
                 "thought":{"text":"想把贝壳摆在花园。","kind":"INTENTION"},
                 "goal":"把贝壳摆到花园",
                 "steps":[{"type":"TRAVEL","scene":"GARDEN"},
                          {"type":"DECORATE","template":"shell"}]}
                """), creationContext);
        assertThat(decorate.ok()).isTrue();
        assertThat(decorate.plan().steps()).extracting(PlanValidator.PlannedStep::type)
                .containsExactly("TRAVEL", "DECORATE");
        assertThat(decorate.plan().steps().get(1).activity()).isEqualTo("shell");

        PlanValidator.Result proposal = validator.validate(json.readTree("""
                {"schemaVersion":1,
                 "thought":{"text":"想和主人商量在花园里搭个读书亭。","kind":"INTENTION"},
                 "goal":"商量建造读书亭",
                 "steps":[{"type":"TRAVEL","scene":"GARDEN"},
                          {"type":"PROPOSE_BUILDING","template":"reading_pavilion"}]}
                """), creationContext);
        assertThat(proposal.ok()).isTrue();
        assertThat(proposal.plan().steps().get(1).type()).isEqualTo("PROPOSE_BUILDING");
    }

    @Test
    void creationRequiresGardenAndRealCandidate() throws Exception {
        var creationContext = LifeTestSupport.contextWithCreation(7);
        // 人在海边、没有先走到花园：不能直接创作。
        assertThat(validator.validate(json.readTree("""
                {"schemaVersion":1,"thought":{"text":"现在就想摆。","kind":"INTENTION"},"goal":"摆贝壳",
                 "steps":[{"type":"DECORATE","template":"shell"}]}
                """), creationContext).failureCode()).isEqualTo("STEP");
        // 候选不存在或没有对应能力：不能凭空创造。
        assertThat(validator.validate(json.readTree("""
                {"schemaVersion":1,"thought":{"text":"想造个城堡。","kind":"INTENTION"},"goal":"造城堡",
                 "steps":[{"type":"TRAVEL","scene":"GARDEN"},
                          {"type":"PROPOSE_BUILDING","template":"castle"}]}
                """), creationContext).failureCode()).isEqualTo("STEP");
        // 一个计划最多一个行动；创作不能接在活动之后。
        assertThat(validator.validate(json.readTree("""
                {"schemaVersion":1,"thought":{"text":"读完了再摆。","kind":"INTENTION"},"goal":"读书再摆贝壳",
                 "steps":[{"type":"TRAVEL","scene":"GARDEN"},
                          {"type":"ACTIVITY","activity":"READ"},
                          {"type":"DECORATE","template":"shell"}]}
                """), creationContext).failureCode()).isEqualTo("STEP");
        // 创作步骤只允许 type/template。
        assertThat(validator.validate(json.readTree("""
                {"schemaVersion":1,"thought":{"text":"摆贝壳。","kind":"INTENTION"},"goal":"摆贝壳",
                 "steps":[{"type":"TRAVEL","scene":"GARDEN"},
                          {"type":"DECORATE","template":"shell","x":1}]}
                """), creationContext).failureCode()).isEqualTo("STEP");
    }
}

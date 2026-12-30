package com.korur.oba.apps.skills.plan.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.plan.entity.Plan;
import com.korur.oba.apps.skills.plan.enums.PlanKind;
import com.korur.oba.apps.skills.session.dto.response.SessionHandoffResponse;

/**
 * The plan page names the unit of the spec each handoff implements only from the handoff's "Scope given"
 * section, and links a spec to the planning handoff of its feature only when that handoff names the spec.
 */
class PlanHandoffHelperUnitTest {

    private static final Instant CAPTURED_AT = Instant.parse("2026-12-01T08:00:00Z");
    private static final String SPEC_PATH = "docs/claude/plans/skills/07_LOOKUP.md";

    private static SessionHandoffResponse aHandoff(String path, String content) {
        return new SessionHandoffResponse(path, "DONE", content, CAPTURED_AT);
    }

    private static Plan aPlan(PlanKind kind, String feature) {
        return Plan.builder()
                .id(UUID.randomUUID())
                .kind(kind)
                .path(SPEC_PATH)
                .feature(feature)
                .build();
    }

    @Nested
    @DisplayName("Naming the unit of the spec a handoff implements")
    class SelectUnitNumber {

        @Test
        @DisplayName("The first unit named in the Scope given section is the handoff's unit")
        void unitInScopeGiven_isTheUnit() {
            // Arrange: a handoff whose Scope given section names unit 12, then unit 3.
            SessionHandoffResponse handoff = aHandoff("lookup/backend/api.md",
                    "# API\n\n## Scope given\n\nTask: Unit 12 of the spec, after unit 3.\n\n## Done\n");

            // Act
            Integer unit = PlanHandoffHelper.selectUnitNumber(handoff);

            // Assert
            assertEquals(12, unit);
        }

        @Test
        @DisplayName("A unit named outside the Scope given section is not the handoff's unit")
        void unitOutsideScopeGiven_isNoUnit() {
            // Arrange: a handoff that names unit 2 only in the section after Scope given.
            SessionHandoffResponse handoff = aHandoff("lookup/backend/api.md",
                    "# API\n\n## Scope given\n\nThe lookup.\n\n## Done\n\nAlso touched unit 2.\n");

            // Act
            Integer unit = PlanHandoffHelper.selectUnitNumber(handoff);

            // Assert
            assertNull(unit);
        }

        @Test
        @DisplayName("A handoff written with Windows line ends still names its unit")
        void windowsLineEnds_stillNameTheUnit() {
            // Arrange: a handoff saved with carriage returns.
            SessionHandoffResponse handoff = aHandoff("lookup/backend/api.md",
                    "# API\r\n\r\n## Scope given\r\n\r\nTask: unit 4 of the spec.\r\n");

            // Act
            Integer unit = PlanHandoffHelper.selectUnitNumber(handoff);

            // Assert
            assertEquals(4, unit);
        }

        @Test
        @DisplayName("A handoff without a Scope given section names no unit")
        void noScopeGiven_isNoUnit() {
            // Arrange: a handoff that names a unit but has no Scope given section.
            SessionHandoffResponse handoff = aHandoff("lookup/backend/api.md", "# API\n\nUnit 5 is done.\n");

            // Act
            Integer unit = PlanHandoffHelper.selectUnitNumber(handoff);

            // Assert
            assertNull(unit);
        }
    }

    @Nested
    @DisplayName("Finding the planning handoff of a spec")
    class SelectPlanningHandoffPath {

        @Test
        @DisplayName("A spec's planning handoff is the feature's planning file that names the spec")
        void specWithItsPlanningHandoff_namesIt() {
            // Arrange: a unit handoff and the feature's planning handoff, which names the spec's path.
            Plan plan = aPlan(PlanKind.SPEC, "lookup");
            List<SessionHandoffResponse> handoffs = List.of(
                    aHandoff("lookup/backend/api.md", "Spec: " + SPEC_PATH),
                    aHandoff("lookup/planning.md", "Spec: " + SPEC_PATH));

            // Act
            String path = PlanHandoffHelper.selectPlanningHandoffPath(plan, handoffs);

            // Assert
            assertEquals("lookup/planning.md", path);
        }

        @Test
        @DisplayName("A planning handoff that names another spec is not the spec's planning handoff")
        void planningHandoffOfAnotherSpec_isNotNamed() {
            // Arrange: the feature's planning handoff names a different spec.
            Plan plan = aPlan(PlanKind.SPEC, "lookup");
            List<SessionHandoffResponse> handoffs = List.of(
                    aHandoff("lookup/planning.md", "Spec: docs/claude/plans/skills/08_OTHER.md"));

            // Act
            String path = PlanHandoffHelper.selectPlanningHandoffPath(plan, handoffs);

            // Assert
            assertNull(path);
        }

        @Test
        @DisplayName("A plan that is not a spec has no planning handoff, even when one names its path")
        void sessionPlan_hasNoPlanningHandoff() {
            // Arrange: a session plan whose feature has a planning handoff naming its path.
            Plan plan = aPlan(PlanKind.SESSION, "lookup");
            List<SessionHandoffResponse> handoffs = List.of(aHandoff("lookup/planning.md", "Spec: " + SPEC_PATH));

            // Act
            String path = PlanHandoffHelper.selectPlanningHandoffPath(plan, handoffs);

            // Assert
            assertNull(path);
        }

        @Test
        @DisplayName("A spec without a feature has no planning handoff")
        void specWithoutFeature_hasNoPlanningHandoff() {
            // Arrange: a spec that names no feature.
            Plan plan = aPlan(PlanKind.SPEC, null);
            List<SessionHandoffResponse> handoffs = List.of(aHandoff("lookup/planning.md", "Spec: " + SPEC_PATH));

            // Act
            String path = PlanHandoffHelper.selectPlanningHandoffPath(plan, handoffs);

            // Assert
            assertNull(path);
        }
    }
}

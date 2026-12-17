package com.korur.oba.apps.kazan.runbook.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.runbook.dto.request.RunbookCreateRequest;
import com.korur.oba.apps.kazan.runbook.dto.request.RunbookStepRequest;
import com.korur.oba.apps.kazan.runbook.dto.request.RunbookUpdateRequest;
import com.korur.oba.apps.kazan.runbook.entity.Runbook;
import com.korur.oba.apps.kazan.runbook.entity.RunbookStep;

/**
 * Purpose:
 * Pins how the steps of a request reach the runbook: in request order at positions 0 to n-1, each pointing at its
 * runbook, and on an update in place of every stored step, on the same managed list.
 *
 * Bigger picture:
 * The agent works the steps in position order, and orphan removal deletes a stored step only when it leaves the
 * managed list, so a replaced list instance would leave old steps behind.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@DisplayName("Putting request steps on a runbook")
class RunbookMapperHelperUnitTest {

    // The helper under test, over the mapper MapStruct generates.
    private final RunbookMapperHelper helper = new RunbookMapperHelper(new RunbookMapperImpl());

    private static List<RunbookStepRequest> stepRequests(String... titles) {
        List<RunbookStepRequest> steps = new ArrayList<>();
        for (String title : titles) {
            steps.add(new RunbookStepRequest(" " + title + " ", title + " instructions", null, title + " done"));
        }
        return steps;
    }

    @Nested
    @DisplayName("Adding the steps of a create request")
    class SetCreateRelations {

        @Test
        @DisplayName("Each step joins the runbook stripped, at its place in the request")
        void createSteps_joinTheRunbookInRequestOrder() {
            // Arrange: a new runbook and a request with two steps.
            Runbook runbook = Runbook.builder().title("Ransomware").build();
            RunbookCreateRequest request = new RunbookCreateRequest("Ransomware", null,
                    stepRequests("Isolate", "Restore"), new ArrayList<>(), new ArrayList<>());

            // Act: the helper adds the steps.
            helper.setCreateRelations(request, runbook);

            // Assert: both steps point at the runbook at positions 0 and 1, with stripped titles.
            assertThat(runbook.getSteps())
                    .extracting(RunbookStep::getPosition, RunbookStep::getTitle, RunbookStep::getRunbook)
                    .containsExactly(tuple(0, "Isolate", runbook), tuple(1, "Restore", runbook));
        }
    }

    @Nested
    @DisplayName("Replacing the steps on an update")
    class SetUpdateRelations {

        @Test
        @DisplayName("The stored steps leave the same managed list and the request's steps take their places")
        void updateSteps_replaceTheStoredStepsOnTheSameList() {
            // Arrange: a stored runbook with three steps and an update with two.
            Runbook runbook = Runbook.builder().id(UUID.randomUUID()).title("Ransomware").build();
            List<RunbookStep> managedSteps = runbook.getSteps();
            List<RunbookStep> storedSteps = new ArrayList<>();
            for (int position = 0; position < 3; position++) {
                RunbookStep step = RunbookStep.builder().id(UUID.randomUUID()).position(position)
                        .title("Old " + position).instructions("Old").expectedOutcome("Old").runbook(runbook)
                        .build();
                storedSteps.add(step);
                managedSteps.add(step);
            }
            RunbookUpdateRequest request = new RunbookUpdateRequest("Ransomware", null,
                    stepRequests("Notify", "Restore"), new ArrayList<>(), new ArrayList<>(), 0);

            // Act: the helper replaces the steps.
            helper.setUpdateRelations(request, runbook);

            // Assert: the list instance is kept, no stored step remains and the new steps sit at 0 and 1.
            assertThat(runbook.getSteps()).isSameAs(managedSteps);
            assertThat(runbook.getSteps()).doesNotContainAnyElementsOf(storedSteps);
            assertThat(runbook.getSteps())
                    .extracting(RunbookStep::getId, RunbookStep::getPosition, RunbookStep::getTitle,
                            RunbookStep::getRunbook)
                    .containsExactly(tuple(null, 0, "Notify", runbook), tuple(null, 1, "Restore", runbook));
        }
    }

    @Nested
    @DisplayName("Replacing the controls and assets of a runbook")
    class SetLinks {

        /**
         * The links become exactly the checked controls and assets; earlier links are dropped.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         */
        @Test
        @DisplayName("The controls and assets are replaced as a whole")
        void links_areReplacedAsAWhole() {
            // Arrange: the runbook links an old control and an old asset.
            Runbook runbook = Runbook.builder().build();
            runbook.getControls().add(ComplianceControl.builder().id(UUID.randomUUID()).build());
            runbook.getAssets().add(ComplianceAsset.builder().id(UUID.randomUUID()).build());
            ComplianceControl newControl = ComplianceControl.builder().id(UUID.randomUUID()).build();
            ComplianceAsset newAsset = ComplianceAsset.builder().id(UUID.randomUUID()).build();

            // Act: the links are replaced.
            helper.setLinks(runbook, List.of(newControl), List.of(newAsset));

            // Assert: only the new control and asset are linked.
            assertThat(runbook.getControls()).containsExactly(newControl);
            assertThat(runbook.getAssets()).containsExactly(newAsset);
        }
    }
}

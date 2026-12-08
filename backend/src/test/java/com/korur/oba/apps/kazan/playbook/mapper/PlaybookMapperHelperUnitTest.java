package com.korur.oba.apps.kazan.playbook.mapper;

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
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookCreateRequest;
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookStepRequest;
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookUpdateRequest;
import com.korur.oba.apps.kazan.playbook.entity.Playbook;
import com.korur.oba.apps.kazan.playbook.entity.PlaybookStep;

/**
 * Purpose:
 * Pins how the steps of a request reach the playbook: in request order at positions 0 to n-1, each pointing at its
 * playbook, and on an update in place of every stored step, on the same managed list.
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
@DisplayName("Putting request steps on a playbook")
class PlaybookMapperHelperUnitTest {

    // The helper under test, over the mapper MapStruct generates.
    private final PlaybookMapperHelper helper = new PlaybookMapperHelper(new PlaybookMapperImpl());

    private static List<PlaybookStepRequest> stepRequests(String... titles) {
        List<PlaybookStepRequest> steps = new ArrayList<>();
        for (String title : titles) {
            steps.add(new PlaybookStepRequest(" " + title + " ", title + " instructions", null, title + " done"));
        }
        return steps;
    }

    @Nested
    @DisplayName("Adding the steps of a create request")
    class SetCreateRelations {

        @Test
        @DisplayName("Each step joins the playbook stripped, at its place in the request")
        void createSteps_joinThePlaybookInRequestOrder() {
            // Arrange: a new playbook and a request with two steps.
            Playbook playbook = Playbook.builder().title("Ransomware").build();
            PlaybookCreateRequest request = new PlaybookCreateRequest("Ransomware", null,
                    stepRequests("Isolate", "Restore"));

            // Act: the helper adds the steps.
            helper.setCreateRelations(request, playbook);

            // Assert: both steps point at the playbook at positions 0 and 1, with stripped titles.
            assertThat(playbook.getSteps())
                    .extracting(PlaybookStep::getPosition, PlaybookStep::getTitle, PlaybookStep::getPlaybook)
                    .containsExactly(tuple(0, "Isolate", playbook), tuple(1, "Restore", playbook));
        }
    }

    @Nested
    @DisplayName("Replacing the steps on an update")
    class SetUpdateRelations {

        @Test
        @DisplayName("The stored steps leave the same managed list and the request's steps take their places")
        void updateSteps_replaceTheStoredStepsOnTheSameList() {
            // Arrange: a stored playbook with three steps and an update with two.
            Playbook playbook = Playbook.builder().id(UUID.randomUUID()).title("Ransomware").build();
            List<PlaybookStep> managedSteps = playbook.getSteps();
            List<PlaybookStep> storedSteps = new ArrayList<>();
            for (int position = 0; position < 3; position++) {
                PlaybookStep step = PlaybookStep.builder().id(UUID.randomUUID()).position(position)
                        .title("Old " + position).instructions("Old").expectedOutcome("Old").playbook(playbook)
                        .build();
                storedSteps.add(step);
                managedSteps.add(step);
            }
            PlaybookUpdateRequest request = new PlaybookUpdateRequest("Ransomware", null,
                    stepRequests("Notify", "Restore"), 0);

            // Act: the helper replaces the steps.
            helper.setUpdateRelations(request, playbook);

            // Assert: the list instance is kept, no stored step remains and the new steps sit at 0 and 1.
            assertThat(playbook.getSteps()).isSameAs(managedSteps);
            assertThat(playbook.getSteps()).doesNotContainAnyElementsOf(storedSteps);
            assertThat(playbook.getSteps())
                    .extracting(PlaybookStep::getId, PlaybookStep::getPosition, PlaybookStep::getTitle,
                            PlaybookStep::getPlaybook)
                    .containsExactly(tuple(null, 0, "Notify", playbook), tuple(null, 1, "Restore", playbook));
        }
    }
}

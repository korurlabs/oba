package com.korur.oba.apps.kazan.playbook.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookCreateRequest;
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookStepRequest;
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookUpdateRequest;
import com.korur.oba.apps.kazan.playbook.dto.response.PlaybookDetailResponse;
import com.korur.oba.apps.kazan.playbook.dto.response.PlaybookListResponse;
import com.korur.oba.apps.kazan.playbook.dto.response.PlaybookStepResponse;
import com.korur.oba.apps.kazan.playbook.entity.Playbook;
import com.korur.oba.apps.kazan.playbook.entity.PlaybookStep;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;

/**
 * Purpose:
 * Pins what the playbook mapper stores and shows: stripped texts, a blank description as none, stripped steps at
 * their position, steps shown with their IDs, and never a field only the service or the mapper helper may set.
 *
 * Bigger picture:
 * Playbooks are read under pressure during an incident, so stray spaces and empty descriptions must not reach the
 * screen, and the key and number a request cannot change must stay as stored.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@DisplayName("Mapping playbooks")
class PlaybookMapperUnitTest {

    // The mapper under test, as MapStruct generates it.
    private final PlaybookMapper mapper = new PlaybookMapperImpl();

    private static List<PlaybookStepRequest> stepsWithSpaces() {
        List<PlaybookStepRequest> steps = new ArrayList<>();
        steps.add(new PlaybookStepRequest(" Isolate ", " Cut the host off ", null, " Host offline "));
        steps.add(new PlaybookStepRequest(" Restore ", " Restore backups ", " pg_restore db ", " Service back "));
        return steps;
    }

    private static PlaybookStep storedStep(String title, int position) {
        return PlaybookStep.builder().id(UUID.randomUUID()).position(position).title(title)
                .instructions(title + " instructions").expectedOutcome(title + " done").build();
    }

    @Nested
    @DisplayName("Building a new playbook from a create request")
    class ToEntity {

        @Test
        @DisplayName("Texts are stripped, a blank description is none and the steps are left to the mapper helper")
        void createRequest_isStoredStripped() {
            // Arrange: every text carries spaces and the description is blank.
            PlaybookCreateRequest request = new PlaybookCreateRequest(" Ransomware ", "   ",
                    stepsWithSpaces());

            // Act: the mapper builds the new playbook.
            Playbook playbook = mapper.toEntity(request);

            // Assert: the stored texts are stripped and the step list is empty, ready for the mapper helper.
            assertThat(playbook.getTitle()).isEqualTo("Ransomware");
            assertThat(playbook.getDescription()).isNull();
            assertThat(playbook.getSteps()).isEmpty();
            assertThat(playbook.getKey()).isNull();
            assertThat(playbook.getOrganizationId()).isNull();
        }
    }

    @Nested
    @DisplayName("Copying an update request onto a stored playbook")
    class UpdateEntity {

        @Test
        @DisplayName("Title and description are replaced while the steps, key, number and version stay as stored")
        void updateRequest_replacesTheContentOnly() {
            // Arrange: a stored playbook with one step and an update with two.
            List<PlaybookStep> storedSteps = new ArrayList<>();
            PlaybookStep oldStep = storedStep("Old", 0);
            storedSteps.add(oldStep);
            Playbook playbook = Playbook.builder().number(4).key("KPBK-04").title("Old")
                    .description("Old").steps(storedSteps).version(7).build();
            PlaybookUpdateRequest request = new PlaybookUpdateRequest(" New ", null,
                    stepsWithSpaces(), 1);

            // Act: the mapper copies the update.
            mapper.updateEntity(playbook, request);

            // Assert: the texts are new; the steps, left to the mapper helper, and the service's fields are untouched.
            assertThat(playbook.getTitle()).isEqualTo("New");
            assertThat(playbook.getDescription()).isNull();
            assertThat(playbook.getSteps()).containsExactly(oldStep);
            assertThat(playbook.getKey()).isEqualTo("KPBK-04");
            assertThat(playbook.getNumber()).isEqualTo(4);
            assertThat(playbook.getVersion()).isEqualTo(7);
        }
    }

    @Nested
    @DisplayName("Building a step from a step of a request")
    class ToStepEntity {

        @Test
        @DisplayName("Texts are stripped, a missing command stays none and the position is the one given")
        void stepRequest_isStoredStrippedAtItsPosition() {
            // Arrange: a step whose texts carry spaces, at the second place.
            PlaybookStepRequest request = new PlaybookStepRequest(" Restore ", " Restore backups ", " pg_restore db ",
                    " Service back ");

            // Act: the mapper builds the step.
            PlaybookStep step = mapper.toStepEntity(request, 1);

            // Assert: the texts are stripped, the position is kept and the playbook is left to the mapper helper.
            assertThat(step.getTitle()).isEqualTo("Restore");
            assertThat(step.getInstructions()).isEqualTo("Restore backups");
            assertThat(step.getCommand()).isEqualTo("pg_restore db");
            assertThat(step.getExpectedOutcome()).isEqualTo("Service back");
            assertThat(step.getPosition()).isEqualTo(1);
            assertThat(step.getPlaybook()).isNull();
            assertThat(step.getId()).isNull();
        }

        @Test
        @DisplayName("A step without a command keeps none")
        void stepWithoutCommand_keepsNone() {
            // Arrange: a step without a command.
            PlaybookStepRequest request = new PlaybookStepRequest("Isolate", "Cut the host off", null, "Host offline");

            // Act: the mapper builds the step.
            PlaybookStep step = mapper.toStepEntity(request, 0);

            // Assert: the command stays empty.
            assertThat(step.getCommand()).isNull();
        }
    }

    @Nested
    @DisplayName("Describing a playbook in the list")
    class ToListResponse {

        @Test
        @DisplayName("The list row carries the key, the title and the step count given")
        void listRow_carriesTheStepCount() {
            // Arrange: a stored playbook.
            Playbook playbook = Playbook.builder().id(UUID.randomUUID()).number(2).key("KPBK-02")
                    .title("Phishing").build();

            // Act: the mapper builds the list row with three steps.
            PlaybookListResponse row = mapper.toListResponse(playbook, 3);

            // Assert: the row shows the playbook and its step count.
            assertThat(row.key()).isEqualTo("KPBK-02");
            assertThat(row.title()).isEqualTo("Phishing");
            assertThat(row.stepCount()).isEqualTo(3);
            assertThat(row.id()).isEqualTo(playbook.getId());
        }
    }

    @Nested
    @DisplayName("Describing one playbook in detail")
    class ToDetailResponse {

        @Test
        @DisplayName("The detail carries the last editor's name and the version for the next update")
        void detail_carriesTheEditorAndTheVersion() {
            // Arrange: a stored playbook last saved by a known member.
            User editor = User.builder().id(UUID.randomUUID())
                .profile(UserProfile.builder().firstName("Ada").lastName("Lovelace").build()).build();
            List<PlaybookStep> steps = new ArrayList<>();
            steps.add(storedStep("Isolate", 0));
            steps.add(storedStep("Restore", 1));
            Playbook playbook = Playbook.builder().id(UUID.randomUUID()).key("KPBK-01")
                    .title("Ransomware").steps(steps).updatedById(editor.getId()).version(5).build();

            // Act: the mapper builds the detail.
            PlaybookDetailResponse detail = mapper.toDetailResponse(playbook, editor);

            // Assert: the editor, the version and the playbook's own ID come through.
            assertThat(detail.updatedByFirstName()).isEqualTo("Ada");
            assertThat(detail.updatedByLastName()).isEqualTo("Lovelace");
            assertThat(detail.version()).isEqualTo(5);
            assertThat(detail.id()).isEqualTo(playbook.getId());
            assertThat(detail.steps()).containsExactly(
                    new PlaybookStepResponse(steps.get(0).getId(), "Isolate", "Isolate instructions", null,
                            "Isolate done"),
                    new PlaybookStepResponse(steps.get(1).getId(), "Restore", "Restore instructions", null,
                            "Restore done"));
        }

        @Test
        @DisplayName("A deleted editor leaves the name empty")
        void noEditor_leavesTheNameEmpty() {
            // Arrange: the member who last saved the playbook is gone.
            Playbook playbook = Playbook.builder().id(UUID.randomUUID()).key("KPBK-01")
                    .title("Ransomware").build();

            // Act: the mapper builds the detail without an editor.
            PlaybookDetailResponse detail = mapper.toDetailResponse(playbook, null);

            // Assert: no name is shown.
            assertThat(detail.updatedByFirstName()).isNull();
            assertThat(detail.updatedByLastName()).isNull();
        }
    }
}

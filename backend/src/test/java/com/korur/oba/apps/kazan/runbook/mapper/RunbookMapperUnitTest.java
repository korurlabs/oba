package com.korur.oba.apps.kazan.runbook.mapper;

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
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.runbook.dto.request.RunbookCreateRequest;
import com.korur.oba.apps.kazan.runbook.dto.request.RunbookStepRequest;
import com.korur.oba.apps.kazan.runbook.dto.request.RunbookUpdateRequest;
import com.korur.oba.apps.kazan.runbook.dto.response.RunbookDetailResponse;
import com.korur.oba.apps.kazan.runbook.dto.response.RunbookListResponse;
import com.korur.oba.apps.kazan.runbook.dto.response.RunbookStepResponse;
import com.korur.oba.apps.kazan.runbook.entity.Runbook;
import com.korur.oba.apps.kazan.runbook.entity.RunbookStep;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;

/**
 * Purpose:
 * Pins what the runbook mapper stores and shows: stripped texts, a blank description as none, stripped steps at
 * their position, steps shown with their IDs, and never a field only the service or the mapper helper may set.
 *
 * Bigger picture:
 * Runbooks are read under pressure during an incident, so stray spaces and empty descriptions must not reach the
 * screen, and the key and number a request cannot change must stay as stored.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-17
 */
@DisplayName("Mapping runbooks")
class RunbookMapperUnitTest {

    // The mapper under test, as MapStruct generates it.
    private final RunbookMapper mapper = new RunbookMapperImpl();

    private static List<RunbookStepRequest> stepsWithSpaces() {
        List<RunbookStepRequest> steps = new ArrayList<>();
        steps.add(new RunbookStepRequest(" Isolate ", " Cut the host off ", null, " Host offline "));
        steps.add(new RunbookStepRequest(" Restore ", " Restore backups ", " pg_restore db ", " Service back "));
        return steps;
    }

    private static RunbookStep storedStep(String title, int position) {
        return RunbookStep.builder().id(UUID.randomUUID()).position(position).title(title)
                .instructions(title + " instructions").expectedOutcome(title + " done").build();
    }

    @Nested
    @DisplayName("Building a new runbook from a create request")
    class ToEntity {

        @Test
        @DisplayName("Texts are stripped, a blank description is none and the steps are left to the mapper helper")
        void createRequest_isStoredStripped() {
            // Arrange: every text carries spaces and the description is blank.
            List<UUID> controlIds = new ArrayList<>();
            controlIds.add(UUID.randomUUID());
            List<UUID> assetIds = new ArrayList<>();
            assetIds.add(UUID.randomUUID());
            RunbookCreateRequest request = new RunbookCreateRequest(" Ransomware ", "   ",
                    stepsWithSpaces(), controlIds, assetIds);

            // Act: the mapper builds the new runbook.
            Runbook runbook = mapper.toEntity(request);

            // Assert: the stored texts are stripped; the steps and the links are empty, left to the mapper helper
            // after the links are checked.
            assertThat(runbook.getTitle()).isEqualTo("Ransomware");
            assertThat(runbook.getDescription()).isNull();
            assertThat(runbook.getSteps()).isEmpty();
            assertThat(runbook.getControls()).isEmpty();
            assertThat(runbook.getAssets()).isEmpty();
            assertThat(runbook.getKey()).isNull();
            assertThat(runbook.getOrganizationId()).isNull();
        }
    }

    @Nested
    @DisplayName("Copying an update request onto a stored runbook")
    class UpdateEntity {

        @Test
        @DisplayName("Title and description are replaced while the steps, links, key, number and version stay as "
                + "stored")
        void updateRequest_replacesTheContentOnly() {
            // Arrange: a stored runbook with one step and an update with two.
            List<RunbookStep> storedSteps = new ArrayList<>();
            RunbookStep oldStep = storedStep("Old", 0);
            storedSteps.add(oldStep);
            Runbook runbook = Runbook.builder().number(4).key("KRBK-04").title("Old")
                    .description("Old").steps(storedSteps).version(7).build();
            ComplianceControl storedControl = ComplianceControl.builder().id(UUID.randomUUID()).build();
            runbook.getControls().add(storedControl);
            ComplianceAsset storedAsset = ComplianceAsset.builder().id(UUID.randomUUID()).build();
            runbook.getAssets().add(storedAsset);
            RunbookUpdateRequest request = new RunbookUpdateRequest(" New ", null,
                    stepsWithSpaces(), new ArrayList<>(), new ArrayList<>(), 1);

            // Act: the mapper copies the update.
            mapper.updateEntity(runbook, request);

            // Assert: the texts are new; the steps, left to the mapper helper, and the service's fields are untouched.
            assertThat(runbook.getTitle()).isEqualTo("New");
            assertThat(runbook.getDescription()).isNull();
            assertThat(runbook.getSteps()).containsExactly(oldStep);
            assertThat(runbook.getControls()).containsExactly(storedControl);
            assertThat(runbook.getAssets()).containsExactly(storedAsset);
            assertThat(runbook.getKey()).isEqualTo("KRBK-04");
            assertThat(runbook.getNumber()).isEqualTo(4);
            assertThat(runbook.getVersion()).isEqualTo(7);
        }
    }

    @Nested
    @DisplayName("Building a step from a step of a request")
    class ToStepEntity {

        @Test
        @DisplayName("Texts are stripped, a missing command stays none and the position is the one given")
        void stepRequest_isStoredStrippedAtItsPosition() {
            // Arrange: a step whose texts carry spaces, at the second place.
            RunbookStepRequest request = new RunbookStepRequest(" Restore ", " Restore backups ", " pg_restore db ",
                    " Service back ");

            // Act: the mapper builds the step.
            RunbookStep step = mapper.toStepEntity(request, 1);

            // Assert: the texts are stripped, the position is kept and the runbook is left to the mapper helper.
            assertThat(step.getTitle()).isEqualTo("Restore");
            assertThat(step.getInstructions()).isEqualTo("Restore backups");
            assertThat(step.getCommand()).isEqualTo("pg_restore db");
            assertThat(step.getExpectedOutcome()).isEqualTo("Service back");
            assertThat(step.getPosition()).isEqualTo(1);
            assertThat(step.getRunbook()).isNull();
            assertThat(step.getId()).isNull();
        }

        @Test
        @DisplayName("A step without a command keeps none")
        void stepWithoutCommand_keepsNone() {
            // Arrange: a step without a command.
            RunbookStepRequest request = new RunbookStepRequest("Isolate", "Cut the host off", null, "Host offline");

            // Act: the mapper builds the step.
            RunbookStep step = mapper.toStepEntity(request, 0);

            // Assert: the command stays empty.
            assertThat(step.getCommand()).isNull();
        }
    }

    @Nested
    @DisplayName("Describing a runbook in the list")
    class ToListResponse {

        @Test
        @DisplayName("The list row carries the key, the title and the step count given")
        void listRow_carriesTheStepCount() {
            // Arrange: a stored runbook.
            Runbook runbook = Runbook.builder().id(UUID.randomUUID()).number(2).key("KRBK-02")
                    .title("Phishing").build();

            // Act: the mapper builds the list row with three steps.
            RunbookListResponse row = mapper.toListResponse(runbook, 3);

            // Assert: the row shows the runbook and its step count.
            assertThat(row.key()).isEqualTo("KRBK-02");
            assertThat(row.title()).isEqualTo("Phishing");
            assertThat(row.stepCount()).isEqualTo(3);
            assertThat(row.id()).isEqualTo(runbook.getId());
        }
    }

    @Nested
    @DisplayName("Describing one runbook in detail")
    class ToDetailResponse {

        @Test
        @DisplayName("The detail carries the last editor's name and the version for the next update")
        void detail_carriesTheEditorAndTheVersion() {
            // Arrange: a stored runbook last saved by a known member.
            User editor = User.builder().id(UUID.randomUUID())
                .profile(UserProfile.builder().firstName("Ada").lastName("Lovelace").build()).build();
            List<RunbookStep> steps = new ArrayList<>();
            steps.add(storedStep("Isolate", 0));
            steps.add(storedStep("Restore", 1));
            Runbook runbook = Runbook.builder().id(UUID.randomUUID()).key("KRBK-01")
                    .title("Ransomware").steps(steps).updatedById(editor.getId()).version(5).build();

            List<ComplianceRequirementControlResponse> controls = new ArrayList<>();
            controls.add(new ComplianceRequirementControlResponse(UUID.randomUUID(), "KCTL-13", "Immutable backups",
                    ComplianceControlOutcome.PASS));
            List<ComplianceAssetSummaryResponse> assets = new ArrayList<>();
            assets.add(new ComplianceAssetSummaryResponse(UUID.randomUUID(), "KAST-03", "Production database",
                    ComplianceAssetLevel.HIGH));

            // Act: the mapper builds the detail.
            RunbookDetailResponse detail = mapper.toDetailResponse(runbook, editor, controls, assets);

            // Assert: the editor, the version, the links and the runbook's own ID come through.
            assertThat(detail.controls()).containsExactlyElementsOf(controls);
            assertThat(detail.assets()).containsExactlyElementsOf(assets);
            assertThat(detail.updatedByFirstName()).isEqualTo("Ada");
            assertThat(detail.updatedByLastName()).isEqualTo("Lovelace");
            assertThat(detail.version()).isEqualTo(5);
            assertThat(detail.id()).isEqualTo(runbook.getId());
            assertThat(detail.steps()).containsExactly(
                    new RunbookStepResponse(steps.get(0).getId(), "Isolate", "Isolate instructions", null,
                            "Isolate done"),
                    new RunbookStepResponse(steps.get(1).getId(), "Restore", "Restore instructions", null,
                            "Restore done"));
        }

        @Test
        @DisplayName("A deleted editor leaves the name empty")
        void noEditor_leavesTheNameEmpty() {
            // Arrange: the member who last saved the runbook is gone.
            Runbook runbook = Runbook.builder().id(UUID.randomUUID()).key("KRBK-01")
                    .title("Ransomware").build();

            // Act: the mapper builds the detail without an editor.
            RunbookDetailResponse detail = mapper.toDetailResponse(runbook, null, new ArrayList<>(), new ArrayList<>());

            // Assert: no name is shown.
            assertThat(detail.updatedByFirstName()).isNull();
            assertThat(detail.updatedByLastName()).isNull();
        }
    }
}

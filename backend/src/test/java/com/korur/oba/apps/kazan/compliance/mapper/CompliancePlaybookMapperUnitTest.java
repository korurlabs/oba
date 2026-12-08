package com.korur.oba.apps.kazan.compliance.mapper;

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
import com.korur.oba.apps.kazan.compliance.dto.embedded.CompliancePlaybookStep;
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePlaybookCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePlaybookUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.CompliancePlaybookDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.CompliancePlaybookListResponse;
import com.korur.oba.apps.kazan.compliance.entity.CompliancePlaybook;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;

/**
 * Purpose:
 * Pins what the playbook mapper stores and shows: stripped texts, a blank description as none, stripped steps in
 * their order, and never a field only the service may set.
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
@DisplayName("Mapping compliance playbooks")
class CompliancePlaybookMapperUnitTest {

    // The mapper under test, as MapStruct generates it.
    private final CompliancePlaybookMapper mapper = new CompliancePlaybookMapperImpl();

    private static List<CompliancePlaybookStep> stepsWithSpaces() {
        List<CompliancePlaybookStep> steps = new ArrayList<>();
        steps.add(new CompliancePlaybookStep(" Isolate ", " Cut the host off ", null, " Host offline "));
        steps.add(new CompliancePlaybookStep(" Restore ", " Restore backups ", " pg_restore db ", " Service back "));
        return steps;
    }

    @Nested
    @DisplayName("Building a new playbook from a create request")
    class ToEntity {

        @Test
        @DisplayName("Texts are stripped, a blank description is none and the steps keep their order")
        void createRequest_isStoredStripped() {
            // Arrange: every text carries spaces and the description is blank.
            CompliancePlaybookCreateRequest request = new CompliancePlaybookCreateRequest(" Ransomware ", "   ",
                    stepsWithSpaces());

            // Act: the mapper builds the new playbook.
            CompliancePlaybook playbook = mapper.toEntity(request);

            // Assert: the stored texts are stripped and a step without a command keeps none.
            assertThat(playbook.getTitle()).isEqualTo("Ransomware");
            assertThat(playbook.getDescription()).isNull();
            assertThat(playbook.getSteps()).containsExactly(
                    new CompliancePlaybookStep("Isolate", "Cut the host off", null, "Host offline"),
                    new CompliancePlaybookStep("Restore", "Restore backups", "pg_restore db", "Service back"));
            assertThat(playbook.getKey()).isNull();
            assertThat(playbook.getOrganizationId()).isNull();
        }
    }

    @Nested
    @DisplayName("Copying an update request onto a stored playbook")
    class UpdateEntity {

        @Test
        @DisplayName("The content is replaced while the key, number and version stay as stored")
        void updateRequest_replacesTheContentOnly() {
            // Arrange: a stored playbook with one step and an update with two.
            List<CompliancePlaybookStep> storedSteps = new ArrayList<>();
            storedSteps.add(new CompliancePlaybookStep("Old", "Old", null, "Old"));
            CompliancePlaybook playbook = CompliancePlaybook.builder().number(4).key("KPBK-04").title("Old")
                    .description("Old").steps(storedSteps).version(7).build();
            CompliancePlaybookUpdateRequest request = new CompliancePlaybookUpdateRequest(" New ", null,
                    stepsWithSpaces(), 1);

            // Act: the mapper copies the update.
            mapper.updateEntity(playbook, request);

            // Assert: the content is new and the fields the service owns are untouched.
            assertThat(playbook.getTitle()).isEqualTo("New");
            assertThat(playbook.getDescription()).isNull();
            assertThat(playbook.getSteps()).hasSize(2);
            assertThat(playbook.getSteps().get(0).title()).isEqualTo("Isolate");
            assertThat(playbook.getKey()).isEqualTo("KPBK-04");
            assertThat(playbook.getNumber()).isEqualTo(4);
            assertThat(playbook.getVersion()).isEqualTo(7);
        }
    }

    @Nested
    @DisplayName("Describing a playbook in the list")
    class ToListResponse {

        @Test
        @DisplayName("The list row carries the key, the title and the step count given")
        void listRow_carriesTheStepCount() {
            // Arrange: a stored playbook.
            CompliancePlaybook playbook = CompliancePlaybook.builder().id(UUID.randomUUID()).number(2).key("KPBK-02")
                    .title("Phishing").build();

            // Act: the mapper builds the list row with three steps.
            CompliancePlaybookListResponse row = mapper.toListResponse(playbook, 3);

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
            CompliancePlaybook playbook = CompliancePlaybook.builder().id(UUID.randomUUID()).key("KPBK-01")
                    .title("Ransomware").steps(stepsWithSpaces()).updatedById(editor.getId()).version(5).build();

            // Act: the mapper builds the detail.
            CompliancePlaybookDetailResponse detail = mapper.toDetailResponse(playbook, editor);

            // Assert: the editor, the version and the playbook's own ID come through.
            assertThat(detail.updatedByFirstName()).isEqualTo("Ada");
            assertThat(detail.updatedByLastName()).isEqualTo("Lovelace");
            assertThat(detail.version()).isEqualTo(5);
            assertThat(detail.id()).isEqualTo(playbook.getId());
            assertThat(detail.steps()).hasSize(2);
        }

        @Test
        @DisplayName("A deleted editor leaves the name empty")
        void noEditor_leavesTheNameEmpty() {
            // Arrange: the member who last saved the playbook is gone.
            CompliancePlaybook playbook = CompliancePlaybook.builder().id(UUID.randomUUID()).key("KPBK-01")
                    .title("Ransomware").build();

            // Act: the mapper builds the detail without an editor.
            CompliancePlaybookDetailResponse detail = mapper.toDetailResponse(playbook, null);

            // Assert: no name is shown.
            assertThat(detail.updatedByFirstName()).isNull();
            assertThat(detail.updatedByLastName()).isNull();
        }
    }
}

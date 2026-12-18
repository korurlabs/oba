package com.korur.oba.apps.kazan.playbook.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.playbook.dto.response.PlaybookDetailResponse;
import com.korur.oba.apps.kazan.playbook.dto.response.PlaybookRunbookResponse;
import com.korur.oba.apps.kazan.playbook.entity.Playbook;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;

/**
 * Purpose:
 * Pins what the playbook detail shows: the playbook's own fields, its runbooks, the controls it implements, the
 * assets its runbooks act on, the last editor and the version for the next update.
 *
 * Bigger picture:
 * An auditor reads the detail to see which controls a playbook implements and which assets it protects, so every
 * field must reach the response unchanged.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-17
 * @updated 2026-12-17
 */
@DisplayName("Mapping playbooks")
class PlaybookMapperUnitTest {

    // The mapper under test, as MapStruct generates it.
    private final PlaybookMapper mapper = new PlaybookMapperImpl();

    @Nested
    @DisplayName("Describing one playbook in detail")
    class ToDetailResponse {

        /**
         * Every field of the detail comes from the playbook, the editor or the lists given.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         */
        @Test
        @DisplayName("The detail carries the playbook, its runbooks, controls and assets, the editor and the version")
        void detail_carriesEveryField() {
            // Arrange: a stored playbook last saved by a known member, with one runbook, control and asset.
            UUID editorId = UUID.randomUUID();
            Instant createdAt = Instant.parse("2026-12-01T09:00:00Z");
            Instant updatedAt = Instant.parse("2026-12-17T09:00:00Z");
            Playbook playbook = Playbook.builder().id(UUID.randomUUID()).number(2).key("KPBK-02").title("Outage")
                    .description("The database is down.").updatedById(editorId).createdAt(createdAt)
                    .updatedAt(updatedAt).version(4).build();
            User editor = User.builder().id(editorId)
                    .profile(UserProfile.builder().firstName("Ada").lastName("Lovelace").build()).build();
            List<PlaybookRunbookResponse> runbooks = List.of(new PlaybookRunbookResponse(UUID.randomUUID(),
                    "KRBK-05", "Fail over"));
            List<ComplianceRequirementControlResponse> controls = List.of(new ComplianceRequirementControlResponse(
                    UUID.randomUUID(), "KCTL-26", "Incident response", ComplianceControlOutcome.PARTIAL));
            List<ComplianceAssetSummaryResponse> assets = List.of(new ComplianceAssetSummaryResponse(
                    UUID.randomUUID(), "KAST-03", "Production database", ComplianceAssetLevel.HIGH));

            // Act: the mapper builds the detail.
            PlaybookDetailResponse detail = mapper.toDetailResponse(playbook, editor, runbooks, controls, assets);

            // Assert: every field is shown as given.
            assertThat(detail.id()).isEqualTo(playbook.getId());
            assertThat(detail.key()).isEqualTo("KPBK-02");
            assertThat(detail.number()).isEqualTo(2);
            assertThat(detail.title()).isEqualTo("Outage");
            assertThat(detail.description()).isEqualTo("The database is down.");
            assertThat(detail.runbooks()).containsExactlyElementsOf(runbooks);
            assertThat(detail.controls()).containsExactlyElementsOf(controls);
            assertThat(detail.assets()).containsExactlyElementsOf(assets);
            assertThat(detail.updatedById()).isEqualTo(editorId);
            assertThat(detail.updatedByFirstName()).isEqualTo("Ada");
            assertThat(detail.updatedByLastName()).isEqualTo("Lovelace");
            assertThat(detail.createdAt()).isEqualTo(createdAt);
            assertThat(detail.updatedAt()).isEqualTo(updatedAt);
            assertThat(detail.version()).isEqualTo(4L);
        }
    }
}

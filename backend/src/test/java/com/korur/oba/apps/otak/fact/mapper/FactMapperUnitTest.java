package com.korur.oba.apps.otak.fact.mapper;

// 1. Framework-level

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.fact.dto.request.FactCreateRequest;
import com.korur.oba.apps.otak.fact.dto.response.FactVersionResponse;
import com.korur.oba.apps.otak.fact.entity.Fact;
import com.korur.oba.apps.otak.fact.entity.FactVersion;
import com.korur.oba.apps.otak.fact.enums.FactStatus;
import com.korur.oba.apps.otak.fact.enums.FactVisibility;

/**
 * Purpose:
 * Tests that a version of a fact is mapped without a changed or a lost value.
 *
 * Bigger picture:
 * People approve the text and see the answer as mapped here, and the service alone decides number and status.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
class FactMapperUnitTest {

    private static final LocalDate END_DATE = LocalDate.of(2027, 12, 31);

    private final FactMapper mapper = new FactMapper();

    @Nested
    @DisplayName("Building a version from a request")
    class ToEntity {

        @Test
        @DisplayName("A version holds the values as sent, and leaves what the service decides unset")
        void request_isCopiedAsSentAndTheRestStaysUnset() {
            // Arrange: the text and the source have spaces around them, which must survive.
            UUID organizationId = UUID.randomUUID();
            UUID ownerUserId = UUID.randomUUID();
            FactCreateRequest request = new FactCreateRequest("SAMPLE-KEY", " Sample text ", " Sample source ",
                    END_DATE, FactVisibility.PUBLIC, ownerUserId);

            // Act: the request becomes a version.
            FactVersion version = mapper.toEntity(organizationId, request);

            // Assert: every value is the one sent.
            assertThat(version.getOrganizationId()).isEqualTo(organizationId);
            assertThat(version.getText()).isEqualTo(" Sample text ");
            assertThat(version.getSource()).isEqualTo(" Sample source ");
            assertThat(version.getEndDate()).isEqualTo(END_DATE);
            assertThat(version.getVisibility()).isEqualTo(FactVisibility.PUBLIC);
            assertThat(version.getOwnerUserId()).isEqualTo(ownerUserId);
            // The fact, number, status and proposer are not the mapper's to choose.
            assertThat(version.getFact()).isNull();
            assertThat(version.getVersionNumber()).isZero();
            assertThat(version.getStatus()).isNull();
            assertThat(version.getProposedByUserId()).isNull();
        }
    }

    @Nested
    @DisplayName("Answering with a version")
    class ToVersionResponse {

        @Test
        @DisplayName("The answer holds every value of the version and the key of its fact")
        void version_isCopiedWithTheKeyOfItsFact() {
            // Arrange: a stored version; its number differs from the counter of its fact.
            UUID versionId = UUID.randomUUID();
            Instant createdAt = Instant.parse("2026-12-27T09:00:00Z");
            Fact fact = Fact.builder().id(UUID.randomUUID()).key("SAMPLE-KEY").latestVersionNumber(3).build();
            FactVersion version = FactVersion.builder().id(versionId).fact(fact).versionNumber(2).text("Sample text")
                    .source("Sample source").endDate(END_DATE).visibility(FactVisibility.INTERNAL)
                    .status(FactStatus.APPROVED).createdAt(createdAt).build();

            // Act: the version becomes an answer.
            FactVersionResponse response = mapper.toVersionResponse(version);

            // Assert: all nine fields match.
            assertThat(response).isEqualTo(new FactVersionResponse(versionId, "SAMPLE-KEY", 2, "Sample text",
                    "Sample source", END_DATE, FactVisibility.INTERNAL, FactStatus.APPROVED, createdAt));
        }
    }
}

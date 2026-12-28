package com.korur.oba.apps.otak.fact.mapper;

// 1. Framework-level

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.fact.dto.request.FactCreateRequest;
import com.korur.oba.apps.otak.fact.dto.response.FactListResponse;
import com.korur.oba.apps.otak.fact.dto.response.FactVersionPublicResponse;
import com.korur.oba.apps.otak.fact.dto.response.FactVersionResponse;
import com.korur.oba.apps.otak.fact.entity.Fact;
import com.korur.oba.apps.otak.fact.entity.FactVersion;
import com.korur.oba.apps.otak.fact.enums.FactStatus;
import com.korur.oba.apps.otak.fact.enums.FactVisibility;

/**
 * Purpose:
 * Tests that a version of a fact, and a fact with its versions, are mapped without a changed or a lost value. The
 * one exception is the response for public content, which leaves the source out on purpose.
 *
 * Bigger picture:
 * People approve the text and see the answer as mapped here, and the service alone decides number and status. An
 * administrator reads the history of a fact in the order of its versions, so mapping must keep that order. The source
 * of a public fact can still be internal, so it must not reach public content.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
class FactMapperUnitTest {

    private static final LocalDate END_DATE = LocalDate.of(2027, 12, 31);
    private static final ObjectMapper JSON = new ObjectMapper();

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

    @Nested
    @DisplayName("Answering with a version for public content")
    class ToVersionPublicResponse {

        @Test
        @DisplayName("The answer holds every value of the version except its source, and the key of its fact")
        void version_isCopiedWithTheKeyOfItsFact() {
            // Arrange: a stored public version that has a source.
            UUID versionId = UUID.randomUUID();
            Instant createdAt = Instant.parse("2026-12-27T09:00:00Z");
            FactVersion version = aPublicVersionWithSource(versionId, createdAt);

            // Act: the version becomes an answer for public content.
            FactVersionPublicResponse response = mapper.toVersionPublicResponse(version);

            // Assert: all eight fields match.
            assertThat(response).isEqualTo(new FactVersionPublicResponse(versionId, "SAMPLE-KEY", 2, "Sample text",
                    END_DATE, FactVisibility.PUBLIC, FactStatus.APPROVED, createdAt));
        }

        @Test
        @DisplayName("The source of a version is nowhere in the JSON for public content")
        void versionWithSource_isWrittenWithoutIt() {
            // Arrange: a stored public version that has a source.
            FactVersion version = aPublicVersionWithSource(UUID.randomUUID(), Instant.parse("2026-12-27T09:00:00Z"));

            // Act: the answer is written as the JSON a reader gets.
            String json = JSON.writeValueAsString(mapper.toVersionPublicResponse(version));

            // Assert: the text is there, but neither the key nor the value of the source.
            assertThat(json).contains("Sample text").doesNotContain("\"source\"", "Sample source");
        }

        // The number of the version differs from the counter of its fact, so a mix-up of the two shows.
        private FactVersion aPublicVersionWithSource(UUID versionId, Instant createdAt) {
            Fact fact = Fact.builder().id(UUID.randomUUID()).key("SAMPLE-KEY").latestVersionNumber(3).build();
            return FactVersion.builder().id(versionId).fact(fact).versionNumber(2).text("Sample text")
                    .source("Sample source").endDate(END_DATE).visibility(FactVisibility.PUBLIC)
                    .status(FactStatus.APPROVED).createdAt(createdAt).build();
        }
    }

    @Nested
    @DisplayName("Listing a fact with its versions")
    class ToListResponse {

        @Test
        @DisplayName("The answer holds the id and key of the fact and every value of its versions, in the given order")
        void factWithVersions_isCopiedWithItsVersionsInOrder() {
            // Arrange: a fact with a newer proposed version and an older approved one, given newest first.
            UUID factId = UUID.randomUUID();
            UUID proposedId = UUID.randomUUID();
            UUID approvedId = UUID.randomUUID();
            Instant newerProposedAt = Instant.parse("2026-12-27T09:00:00Z");
            Instant olderProposedAt = Instant.parse("2026-12-20T09:00:00Z");
            Fact fact = Fact.builder().id(factId).key("SAMPLE-KEY").latestVersionNumber(2).build();
            FactVersion proposed = FactVersion.builder().id(proposedId).fact(fact).versionNumber(2).text("New text")
                    .source("New source").endDate(END_DATE).visibility(FactVisibility.PUBLIC)
                    .status(FactStatus.PROPOSED).createdAt(newerProposedAt).build();
            FactVersion approved = FactVersion.builder().id(approvedId).fact(fact).versionNumber(1).text("Old text")
                    .source("Old source").endDate(END_DATE.minusYears(1)).visibility(FactVisibility.INTERNAL)
                    .status(FactStatus.APPROVED).createdAt(olderProposedAt).build();

            // Act: the fact and its versions become one answer.
            FactListResponse response = mapper.toListResponse(fact, List.of(proposed, approved));

            // Assert: the fact and all fields of both versions match, the newest version still first.
            assertThat(response).isEqualTo(new FactListResponse(factId, "SAMPLE-KEY", List.of(
                    new FactVersionResponse(proposedId, "SAMPLE-KEY", 2, "New text", "New source", END_DATE,
                            FactVisibility.PUBLIC, FactStatus.PROPOSED, newerProposedAt),
                    new FactVersionResponse(approvedId, "SAMPLE-KEY", 1, "Old text", "Old source",
                            END_DATE.minusYears(1), FactVisibility.INTERNAL, FactStatus.APPROVED, olderProposedAt))));
        }

        @Test
        @DisplayName("A fact without versions is answered with an empty list, not a missing one")
        void factWithoutVersions_hasAnEmptyList() {
            // Arrange: a fact that has no version yet.
            UUID factId = UUID.randomUUID();
            Fact fact = Fact.builder().id(factId).key("SAMPLE-KEY").latestVersionNumber(0).build();

            // Act: the fact becomes an answer.
            FactListResponse response = mapper.toListResponse(fact, List.of());

            // Assert: the fact is there and its list of versions is empty.
            assertThat(response).isEqualTo(new FactListResponse(factId, "SAMPLE-KEY", List.of()));
        }
    }
}

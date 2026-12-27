package com.korur.oba.apps.otak.fact.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.fact.entity.Fact;
import com.korur.oba.apps.otak.fact.entity.FactVersion;
import com.korur.oba.apps.otak.fact.enums.FactStatus;
import com.korur.oba.apps.otak.fact.enums.FactVisibility;
import com.korur.oba.apps.otak.fact.repository.FactRepository;
import com.korur.oba.apps.otak.fact.repository.FactVersionRepository;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Purpose:
 * Proves that every column reads back as stored, stored content cannot change, lookups stay in one organization and the
 * versions of several facts come newest first.
 *
 * Bigger picture:
 * Runs against the migrated PostgreSQL schema, because its native enums and fixed columns only show there.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
class FactVersionRepositoryIT extends ObaIntegrationTest {

    private static final LocalDate END_DATE = LocalDate.of(2030, 1, 31);
    private static final Instant APPROVED_AT = Instant.parse("2026-11-01T10:00:00Z");
    private static final Instant RETIRED_AT = Instant.parse("2026-11-02T10:00:00Z");

    @Autowired private FactRepository factRepository;
    @Autowired private FactVersionRepository factVersionRepository;

    private UUID organizationId;
    private Fact fact;

    @BeforeEach
    void setUp() {
        organizationId = createOrganization().getId();
        fact = saveFact("SAMPLE-KEY-A");
    }

    private Fact saveFact(String key) {
        return factRepository.saveAndFlush(Fact.builder().organizationId(organizationId).key(key).latestVersionNumber(1)
                .build());
    }

    private FactVersion.FactVersionBuilder<?, ?> version(int number, FactStatus status) {
        return FactVersion.builder().fact(fact).organizationId(organizationId).versionNumber(number).text("Sample text")
                .source("Sample source").endDate(END_DATE).visibility(FactVisibility.INTERNAL).status(status);
    }

    private FactVersion saveRetiredVersion(int number) {
        return factVersionRepository.saveAndFlush(version(number, FactStatus.RETIRED).retiredAt(RETIRED_AT).build());
    }

    @Nested
    @DisplayName("Store a version")
    class Save {

        // Every column equals what was written; the database keeps the audit moments to the microsecond.
        private void assertStored(FactVersion saved, FactVersion read) {
            assertThat(read).usingRecursiveComparison().ignoringFields("fact", "createdAt", "updatedAt").isEqualTo(saved);
            assertEquals(fact.getId(), read.getFact().getId());
            assertThat(read.getCreatedAt()).isCloseTo(saved.getCreatedAt(), within(1, ChronoUnit.MICROS));
            assertThat(read.getUpdatedAt()).isCloseTo(saved.getUpdatedAt(), within(1, ChronoUnit.MICROS));
        }

        @Test
        @DisplayName("A proposed version is read back with no decision")
        void proposedVersion_readsBackEveryColumn() {
            // Arrange: a proposal with its people
            FactVersion saved = factVersionRepository.saveAndFlush(version(1, FactStatus.PROPOSED)
                    .ownerUserId(createUser().getId()).proposedByUserId(createUser().getId()).build());

            // Act: read it again
            FactVersion read = factVersionRepository.findById(saved.getId()).orElseThrow();

            // Assert: the content as stored and the decision columns empty, as written
            assertStored(saved, read);
        }

        @Test
        @DisplayName("A retired version is read back with both decisions")
        void retiredVersion_readsBackEveryColumn() {
            // Arrange: a public version that was approved and then retired
            FactVersion saved = factVersionRepository.saveAndFlush(version(2, FactStatus.RETIRED)
                    .visibility(FactVisibility.PUBLIC).ownerUserId(createUser().getId())
                    .proposedByUserId(createUser().getId()).approvedByUserId(createUser().getId())
                    .approvedAt(APPROVED_AT).retiredByUserId(createUser().getId()).retiredAt(RETIRED_AT).build());

            // Act: read it again
            FactVersion read = factVersionRepository.findById(saved.getId()).orElseThrow();

            // Assert: the content and both decisions as stored
            assertStored(saved, read);
        }

        @Test
        @DisplayName("The content of a stored version cannot change, only its decision")
        void contentChanged_storesOnlyTheDecision() {
            // Arrange: a stored proposal, then every fixed field changed together with a decision
            UUID ownerId = createUser().getId();
            UUID proposerId = createUser().getId();
            FactVersion saved = factVersionRepository.saveAndFlush(version(1, FactStatus.PROPOSED).ownerUserId(ownerId)
                    .proposedByUserId(proposerId).build());
            saved.setFact(saveFact("SAMPLE-KEY-B"));
            saved.setOrganizationId(createOrganization().getId());
            saved.setVersionNumber(2);
            saved.setText("Other sample text");
            saved.setSource("Other sample source");
            saved.setEndDate(END_DATE.plusDays(1));
            saved.setVisibility(FactVisibility.PUBLIC);
            saved.setOwnerUserId(createUser().getId());
            saved.setProposedByUserId(createUser().getId());
            saved.setStatus(FactStatus.APPROVED);
            saved.setApprovedAt(APPROVED_AT);

            // Act: save the change
            factVersionRepository.saveAndFlush(saved);

            // Assert: the database holds the old content and the new decision
            assertEquals(1, count("""
                    SELECT count(*) FROM otak.fact_versions
                    WHERE id = ? AND fact_id = ? AND organization_id = ? AND version_number = 1
                      AND text = 'Sample text' AND source = 'Sample source' AND end_date = DATE '2030-01-31'
                      AND visibility = 'INTERNAL' AND owner_user_id = ? AND proposed_by_user_id = ?
                      AND status = 'APPROVED' AND approved_at = TIMESTAMPTZ '2026-11-01T10:00:00Z'
                    """, saved.getId(), fact.getId(), organizationId, ownerId, proposerId));
        }
    }

    @Nested
    @DisplayName("Find one version")
    class FindByIdAndOrganizationId {

        @Test
        @DisplayName("The organization finds its version")
        void ownVersion_returnsIt() {
            // Arrange: a stored version
            FactVersion saved = saveRetiredVersion(1);

            // Act: find it
            Optional<FactVersion> found =
                    factVersionRepository.findByIdAndOrganizationId(saved.getId(), organizationId);

            // Assert: the same version
            assertEquals(saved.getId(), found.orElseThrow().getId());
        }

        @Test
        @DisplayName("An unknown id and another organization find nothing")
        void unknownIdOrOtherOrganization_returnsEmpty() {
            // Arrange: a stored version
            FactVersion saved = saveRetiredVersion(1);

            // Act: ask for what is not there for the caller
            Optional<FactVersion> unknownId =
                    factVersionRepository.findByIdAndOrganizationId(UUID.randomUUID(), organizationId);
            Optional<FactVersion> otherOrganization =
                    factVersionRepository.findByIdAndOrganizationId(saved.getId(), createOrganization().getId());

            // Assert: both are empty
            assertTrue(unknownId.isEmpty());
            assertTrue(otherOrganization.isEmpty());
        }
    }

    @Nested
    @DisplayName("Find the open proposal or the approved version")
    class FindByFactIdAndOrganizationIdAndStatus {

        private Optional<FactVersion> find(UUID ownerOrganizationId, FactStatus status) {
            return factVersionRepository.findByFactIdAndOrganizationIdAndStatus(
                    fact.getId(), ownerOrganizationId, status);
        }

        @Test
        @DisplayName("The proposed and the approved version are found next to a retired one")
        void proposedAndApprovedNextToRetired_returnsEach() {
            // Arrange: one version in each status
            saveRetiredVersion(1);
            FactVersion approved = factVersionRepository.saveAndFlush(version(2, FactStatus.APPROVED)
                    .approvedAt(APPROVED_AT).build());
            FactVersion proposed = factVersionRepository.saveAndFlush(version(3, FactStatus.PROPOSED).build());

            // Act: ask for both
            Optional<FactVersion> foundProposed = find(organizationId, FactStatus.PROPOSED);
            Optional<FactVersion> foundApproved = find(organizationId, FactStatus.APPROVED);

            // Assert: each status gives its own version
            assertEquals(proposed.getId(), foundProposed.orElseThrow().getId());
            assertEquals(approved.getId(), foundApproved.orElseThrow().getId());
        }

        @Test
        @DisplayName("A fact with no version in the status gives nothing")
        void noVersionInTheStatus_returnsEmpty() {
            // Arrange: only a retired version
            saveRetiredVersion(1);

            // Act: ask for a proposal and an approved version
            Optional<FactVersion> proposed = find(organizationId, FactStatus.PROPOSED);
            Optional<FactVersion> approved = find(organizationId, FactStatus.APPROVED);

            // Assert: there is neither
            assertTrue(proposed.isEmpty());
            assertTrue(approved.isEmpty());
        }

        @Test
        @DisplayName("Another organization finds nothing")
        void otherOrganization_returnsEmpty() {
            // Arrange: an open proposal
            factVersionRepository.saveAndFlush(version(1, FactStatus.PROPOSED).build());

            // Act: another organization asks for it
            Optional<FactVersion> found = find(createOrganization().getId(), FactStatus.PROPOSED);

            // Assert: nothing
            assertTrue(found.isEmpty());
        }
    }

    @Nested
    @DisplayName("Find the versions of several facts")
    class FindByOrganizationIdAndFactIdIn {

        @Test
        @DisplayName("The versions of all requested facts come newest first, in every status")
        void severalFacts_returnsEveryStatusNewestFirst() {
            // Arrange
            // One fact with a version in each status
            FactVersion retired = saveRetiredVersion(1);
            FactVersion approved = factVersionRepository.saveAndFlush(version(2, FactStatus.APPROVED)
                    .approvedAt(APPROVED_AT).build());
            FactVersion proposed = factVersionRepository.saveAndFlush(version(4, FactStatus.PROPOSED).build());
            // A second fact, whose version number falls between those of the first
            Fact otherFact = saveFact("SAMPLE-KEY-B");
            FactVersion versionOfOtherFact = factVersionRepository.saveAndFlush(version(3, FactStatus.PROPOSED)
                    .fact(otherFact).build());

            // Act: ask for the versions of both facts
            List<FactVersion> versions = factVersionRepository.findByOrganizationIdAndFactIdIn(organizationId,
                    List.of(fact.getId(), otherFact.getId()));

            // Assert: all four, highest number first
            assertThat(versions).extracting(FactVersion::getId).containsExactly(proposed.getId(),
                    versionOfOtherFact.getId(), approved.getId(), retired.getId());
        }

        @Test
        @DisplayName("The versions of a fact that was not asked for are left out")
        void factNotRequested_isLeftOut() {
            // Arrange: two facts of the organization, each with a version
            FactVersion requested = saveRetiredVersion(1);
            factVersionRepository.saveAndFlush(version(1, FactStatus.PROPOSED).fact(saveFact("SAMPLE-KEY-B")).build());

            // Act: ask for the versions of the first fact only
            List<FactVersion> versions =
                    factVersionRepository.findByOrganizationIdAndFactIdIn(organizationId, List.of(fact.getId()));

            // Assert: only its version
            assertThat(versions).extracting(FactVersion::getId).containsExactly(requested.getId());
        }

        @Test
        @DisplayName("Another organization finds nothing for the same facts")
        void otherOrganization_returnsEmpty() {
            // Arrange: a fact with a version
            saveRetiredVersion(1);

            // Act: another organization asks for the versions of that fact
            List<FactVersion> versions = factVersionRepository.findByOrganizationIdAndFactIdIn(
                    createOrganization().getId(), List.of(fact.getId()));

            // Assert: nothing
            assertTrue(versions.isEmpty());
        }
    }
}

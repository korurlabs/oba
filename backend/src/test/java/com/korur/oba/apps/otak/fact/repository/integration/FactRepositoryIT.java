package com.korur.oba.apps.otak.fact.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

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
 * Proves the insert that tolerates an existing key, the lookup by key, the page of one organization's facts, the locks
 * that serialise writes on a fact and the fixed columns.
 *
 * Bigger picture:
 * Runs against the migrated PostgreSQL schema, because what the repository protects lives in the database.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
class FactRepositoryIT extends ObaIntegrationTest {

    private static final String KEY = "SAMPLE-KEY-A";

    @Autowired private FactRepository factRepository;
    @Autowired private FactVersionRepository factVersionRepository;
    @Autowired private PlatformTransactionManager transactionManager;

    private TransactionTemplate transaction;
    private UUID organizationId;

    @BeforeEach
    void setUp() {
        transaction = new TransactionTemplate(transactionManager);
        organizationId = createOrganization().getId();
    }

    private Fact saveFact() {
        return saveFact(organizationId, KEY);
    }

    private Fact saveFact(UUID ownerOrganizationId, String key) {
        return factRepository.saveAndFlush(Fact.builder().organizationId(ownerOrganizationId).key(key)
                .latestVersionNumber(1).build());
    }

    private FactVersion saveProposedVersion(Fact fact) {
        return factVersionRepository.saveAndFlush(FactVersion.builder().fact(fact).organizationId(organizationId)
                .versionNumber(1).text("Sample text").source("Sample source").endDate(LocalDate.of(2030, 1, 31))
                .visibility(FactVisibility.INTERNAL).status(FactStatus.PROPOSED).build());
    }

    private Integer insertIfAbsent(UUID ownerOrganizationId) {
        return transaction.execute(status -> factRepository.insertIfAbsent(ownerOrganizationId, KEY));
    }

    // The rows a second transaction can lock at once: none while another one holds the row.
    private List<UUID> lockableRows(String table, UUID id) {
        TransactionTemplate second = new TransactionTemplate(transactionManager);
        second.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        String sql = "SELECT id FROM " + table + " WHERE id = ? FOR UPDATE SKIP LOCKED";
        return second.execute(status -> jdbcTemplate.queryForList(sql, UUID.class, id));
    }

    @Nested
    @DisplayName("Store a fact")
    class Save {

        @Test
        @DisplayName("Every column is read back as stored")
        void newFact_readsBackEveryColumn() {
            // Arrange: a stored fact
            Fact saved = saveFact();

            // Act: read it again
            Fact read = factRepository.findById(saved.getId()).orElseThrow();

            // Assert: nothing was lost; the database keeps moments to the microsecond
            assertThat(read).usingRecursiveComparison().ignoringFields("createdAt", "updatedAt").isEqualTo(saved);
            assertThat(read.getCreatedAt()).isCloseTo(saved.getCreatedAt(), within(1, ChronoUnit.MICROS));
            assertThat(read.getUpdatedAt()).isCloseTo(saved.getUpdatedAt(), within(1, ChronoUnit.MICROS));
        }

        @Test
        @DisplayName("Only the version counter of a stored fact can change")
        void organizationAndKeyChanged_storesOnlyTheCounter() {
            // Arrange: a stored fact with every field changed
            Fact fact = saveFact();
            fact.setOrganizationId(createOrganization().getId());
            fact.setKey("SAMPLE-KEY-B");
            fact.setLatestVersionNumber(2);

            // Act: save the change
            factRepository.saveAndFlush(fact);

            // Assert: the organization and the key are the old ones
            assertEquals(1, count("SELECT count(*) FROM otak.facts WHERE id = ? AND organization_id = ?"
                    + " AND key = ? AND latest_version_number = 2", fact.getId(), organizationId, KEY));
        }
    }

    @Nested
    @DisplayName("Create the fact of a key unless it exists")
    class InsertIfAbsent {

        @Test
        @DisplayName("The second write of a key leaves the fact and its counter as they are")
        void keyExists_insertsNothingAndKeepsTheCounter() {
            // Arrange: the key was written once and has versions since
            Integer first = insertIfAbsent(organizationId);
            jdbcTemplate.update("UPDATE otak.facts SET latest_version_number = 3 WHERE organization_id = ?",
                    organizationId);

            // Act: write the key again
            Integer second = insertIfAbsent(organizationId);

            // Assert: one row, with its counter
            assertEquals(1, first);
            assertEquals(0, second);
            assertEquals(1, count("SELECT count(*) FROM otak.facts WHERE organization_id = ?", organizationId));
            assertEquals(3, count("SELECT latest_version_number FROM otak.facts WHERE organization_id = ?",
                    organizationId));
        }

        @Test
        @DisplayName("Each organization has its own fact of a key")
        void sameKeyInAnotherOrganization_inserts() {
            // Arrange: the key exists in one organization
            insertIfAbsent(organizationId);

            // Act: another organization writes it
            Integer inserted = insertIfAbsent(createOrganization().getId());

            // Assert: it gets its own fact
            assertEquals(1, inserted);
        }
    }

    @Nested
    @DisplayName("Find the fact of a key")
    class FindByOrganizationIdAndKey {

        @Test
        @DisplayName("The organization finds its fact")
        void ownKey_returnsTheFact() {
            // Arrange: a stored fact
            Fact fact = saveFact();

            // Act: find it by its key
            Optional<Fact> found = factRepository.findByOrganizationIdAndKey(organizationId, KEY);

            // Assert: the same fact
            assertEquals(fact.getId(), found.orElseThrow().getId());
        }

        @Test
        @DisplayName("An unknown key finds nothing")
        void unknownKey_returnsEmpty() {
            // Arrange: a stored fact with another key
            saveFact();

            // Act: ask for a key the organization does not have
            Optional<Fact> found = factRepository.findByOrganizationIdAndKey(organizationId, "SAMPLE-KEY-B");

            // Assert: nothing is found
            assertTrue(found.isEmpty());
        }

        @Test
        @DisplayName("Another organization does not find the fact")
        void otherOrganization_returnsEmpty() {
            // Arrange: a fact of one organization
            saveFact();

            // Act: another organization asks for its key
            Optional<Fact> found = factRepository.findByOrganizationIdAndKey(createOrganization().getId(), KEY);

            // Assert: nothing is found
            assertTrue(found.isEmpty());
        }
    }

    @Nested
    @DisplayName("Page through the facts of an organization")
    class FindByOrganizationId {

        @Test
        @DisplayName("A page holds only the organization's facts, in the requested order, and counts all of them")
        void factsOfTwoOrganizations_returnsOwnFactsInOrderWithTheirTotal() {
            // Arrange
            // Three facts, stored in neither key order nor its reverse
            Fact middle = saveFact(organizationId, "SAMPLE-KEY-B");
            saveFact(organizationId, "SAMPLE-KEY-A");
            Fact last = saveFact(organizationId, "SAMPLE-KEY-C");
            // Another organization has a key of its own and one that both use
            UUID otherOrganizationId = createOrganization().getId();
            saveFact(otherOrganizationId, "SAMPLE-KEY-C");
            saveFact(otherOrganizationId, "SAMPLE-KEY-D");

            // Act: ask for the first two facts, last key first
            Page<Fact> page = factRepository.findByOrganizationId(organizationId,
                    PageRequest.of(0, 2, Sort.by(Sort.Direction.DESC, "key")));

            // Assert: the two last keys of the organization, out of its three facts
            assertThat(page.getContent()).extracting(Fact::getId).containsExactly(last.getId(), middle.getId());
            assertEquals(3, page.getTotalElements());
        }
    }

    @Nested
    @DisplayName("Lock the fact of a key")
    class FindByOrganizationIdAndKeyForUpdate {

        private Optional<Fact> lock(UUID ownerOrganizationId, String key) {
            return transaction.execute(status ->
                    factRepository.findByOrganizationIdAndKeyForUpdate(ownerOrganizationId, key));
        }

        @Test
        @DisplayName("The organization finds its fact")
        void ownKey_returnsTheFact() {
            // Arrange: a stored fact
            Fact fact = saveFact();

            // Act: lock it by its key
            Optional<Fact> found = lock(organizationId, KEY);

            // Assert: the same fact
            assertEquals(fact.getId(), found.orElseThrow().getId());
        }

        @Test
        @DisplayName("An unknown key and another organization find nothing")
        void unknownKeyOrOtherOrganization_returnsEmpty() {
            // Arrange: a stored fact
            saveFact();

            // Act: ask for what is not there for the caller
            Optional<Fact> unknownKey = lock(organizationId, "SAMPLE-KEY-B");
            Optional<Fact> otherOrganization = lock(createOrganization().getId(), KEY);

            // Assert: both are empty
            assertTrue(unknownKey.isEmpty());
            assertTrue(otherOrganization.isEmpty());
        }

        @Test
        @DisplayName("No other transaction can lock the fact until the first one ends")
        void ownKey_holdsTheRowLock() {
            // Arrange: a stored fact that nobody holds
            Fact fact = saveFact();
            assertEquals(List.of(fact.getId()), lockableRows("otak.facts", fact.getId()));

            transaction.executeWithoutResult(status -> {
                // Act: lock it by its key
                factRepository.findByOrganizationIdAndKeyForUpdate(organizationId, KEY).orElseThrow();

                // Assert: a second transaction skips it
                assertEquals(List.of(), lockableRows("otak.facts", fact.getId()));
            });
        }
    }

    @Nested
    @DisplayName("Lock the fact of a version")
    class FindByVersionIdAndOrganizationIdForUpdate {

        private Optional<Fact> lock(UUID versionId, UUID ownerOrganizationId) {
            return transaction.execute(status ->
                    factRepository.findByVersionIdAndOrganizationIdForUpdate(versionId, ownerOrganizationId));
        }

        @Test
        @DisplayName("The organization finds the fact its version belongs to")
        void ownVersion_returnsTheParent() {
            // Arrange: a fact with a version
            Fact fact = saveFact();
            FactVersion version = saveProposedVersion(fact);

            // Act: lock through the version
            Optional<Fact> found = lock(version.getId(), organizationId);

            // Assert: the parent fact
            assertEquals(fact.getId(), found.orElseThrow().getId());
        }

        @Test
        @DisplayName("An unknown version and another organization find nothing")
        void unknownVersionOrOtherOrganization_returnsEmpty() {
            // Arrange: a fact with a version
            FactVersion version = saveProposedVersion(saveFact());

            // Act: ask for what is not there for the caller
            Optional<Fact> unknownVersion = lock(UUID.randomUUID(), organizationId);
            Optional<Fact> otherOrganization = lock(version.getId(), createOrganization().getId());

            // Assert: both are empty
            assertTrue(unknownVersion.isEmpty());
            assertTrue(otherOrganization.isEmpty());
        }

        @Test
        @DisplayName("Only the fact is locked, not the version")
        void ownVersion_locksTheFactAndLeavesTheVersionFree() {
            // Arrange: a fact with a version
            Fact fact = saveFact();
            FactVersion version = saveProposedVersion(fact);

            transaction.executeWithoutResult(status -> {
                // Act: lock through the version
                factRepository.findByVersionIdAndOrganizationIdForUpdate(version.getId(), organizationId).orElseThrow();

                // Assert: the fact is held and the version is free
                assertEquals(List.of(), lockableRows("otak.facts", fact.getId()));
                assertEquals(List.of(version.getId()), lockableRows("otak.fact_versions", version.getId()));
            });
        }

        @Test
        @DisplayName("The version is read after the lock, with the status it has then")
        void ownVersion_doesNotLoadTheVersion() {
            // Arrange: a proposed version
            FactVersion version = saveProposedVersion(saveFact());

            transaction.executeWithoutResult(status -> {
                // Act: lock the fact, then the status changes before the version is read
                factRepository.findByVersionIdAndOrganizationIdForUpdate(version.getId(), organizationId).orElseThrow();
                jdbcTemplate.update("UPDATE otak.fact_versions SET status = 'APPROVED', approved_at = now()"
                        + " WHERE id = ?", version.getId());
                FactVersion read = factVersionRepository.findByIdAndOrganizationId(version.getId(), organizationId)
                        .orElseThrow();

                // Assert: the new status, so the lock had not loaded the version
                assertEquals(FactStatus.APPROVED, read.getStatus());
            });
        }
    }
}

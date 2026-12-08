package com.korur.oba.shrine.keysequence.repository.integration;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// 3. Java SDK
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

// 4. Internal
import com.korur.oba.shrine.keysequence.enums.KeySequenceKind;
import com.korur.oba.shrine.keysequence.repository.KeySequenceRepository;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Purpose:
 * Runs the key sequence statements against the Flyway-migrated PostgreSQL schema: the first claim creates the row
 * with the default prefix, every kind and organization counts on its own, a prefix save keeps the counter, and
 * claims from several threads give distinct, gapless numbers.
 *
 * Bigger picture:
 * Every key of a compliance entity or vulnerability (KCTL-01, KVE-12) comes from one counter row, so a number handed
 * out twice or skipped would break the register that an audit cites.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
class KeySequenceRepositoryIT extends ObaIntegrationTest {

    private static final int CLAIMERS = 20;

    // The organization of this test; a fresh one per test keeps tests independent.
    private final UUID organizationId = UUID.randomUUID();

    // Repository under test.
    @Autowired
    private KeySequenceRepository repository;

    // Inserts the organization and reads rows past the JPA layer.
    @Autowired
    private JdbcTemplate jdbc;

    // Runs each statement in its own committed transaction, as a request would.
    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void insertOrganization() {
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')",
                organizationId, "itest org " + organizationId);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM shrine.organizations WHERE id = ?", organizationId);
    }

    private int claim(UUID organization, KeySequenceKind kind) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        Integer number = template.execute(status ->
                repository.incrementAndGetCounter(organization, kind.name(), kind.getDefaultPrefix()));
        return number.intValue();
    }

    private String savePrefix(UUID organization, KeySequenceKind kind, String prefix) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        return template.execute(status -> repository.upsertPrefix(organization, kind.name(), prefix));
    }

    private Optional<String> readPrefix(UUID organization, KeySequenceKind kind) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        return template.execute(status -> repository.findPrefixByOrganizationIdAndKind(organization, kind));
    }

    private int storedCounter(UUID organization, KeySequenceKind kind) {
        return jdbc.queryForObject("SELECT counter FROM shrine.key_sequences WHERE organization_id = ? "
                + "AND kind = CAST(? AS shrine_key_sequence_kind_enum)", Integer.class, organization, kind.name());
    }

    private long rowCount(UUID organization) {
        return jdbc.queryForObject("SELECT count(*) FROM shrine.key_sequences WHERE organization_id = ?",
                Long.class, organization);
    }

    private Map<String, Object> storedRow(UUID organization, KeySequenceKind kind) {
        return jdbc.queryForMap("SELECT id, created_at, updated_at FROM shrine.key_sequences WHERE organization_id = ? "
                + "AND kind = CAST(? AS shrine_key_sequence_kind_enum)", organization, kind.name());
    }

    private List<Integer> claimConcurrently(List<KeySequenceKind> kinds) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(kinds.size());
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Integer>> futures = new ArrayList<>();
            for (KeySequenceKind kind : kinds) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return claim(organizationId, kind);
                }));
            }
            start.countDown();
            List<Integer> numbers = new ArrayList<>();
            for (Future<Integer> future : futures) {
                numbers.add(future.get(60, TimeUnit.SECONDS));
            }
            return numbers;
        } finally {
            pool.shutdownNow();
        }
    }

    @Nested
    @DisplayName("incrementAndGetCounter")
    class IncrementAndGetCounter {

        @Test
        @DisplayName("The first claim of a kind creates the row with the default prefix and answers 1")
        void firstClaim_createsTheRowWithTheDefaultPrefix() {
            // Arrange: no row exists for the organization.
            assertEquals(0, rowCount(organizationId));

            // Act
            int number = claim(organizationId, KeySequenceKind.POLICY);

            // Assert
            assertEquals(1, number);
            assertEquals(Optional.of("KPOL"), readPrefix(organizationId, KeySequenceKind.POLICY));
            assertEquals(1, storedCounter(organizationId, KeySequenceKind.POLICY));
        }

        @Test
        @DisplayName("The first claim gives the row an id and timestamps; a later claim keeps id and creation time")
        void firstClaim_givesTheRowAnIdAndTimestamps() {
            // Arrange: the row created by a first claim.
            claim(organizationId, KeySequenceKind.RISK);
            Map<String, Object> created = storedRow(organizationId, KeySequenceKind.RISK);

            // Act
            claim(organizationId, KeySequenceKind.RISK);
            Map<String, Object> claimedAgain = storedRow(organizationId, KeySequenceKind.RISK);

            // Assert
            assertNotNull(created.get("id"));
            assertNotNull(created.get("created_at"));
            assertNotNull(created.get("updated_at"));
            assertEquals(created.get("id"), claimedAgain.get("id"));
            assertEquals(created.get("created_at"), claimedAgain.get("created_at"));
            Timestamp firstUpdate = (Timestamp) created.get("updated_at");
            Timestamp secondUpdate = (Timestamp) claimedAgain.get("updated_at");
            assertFalse(secondUpdate.before(firstUpdate));
        }

        @Test
        @DisplayName("Later claims of one kind count 2, 3, 4 and keep the prefix in force")
        void laterClaims_incrementAndKeepThePrefix() {
            // Arrange: a saved prefix and one claim.
            savePrefix(organizationId, KeySequenceKind.CONTROL, "ISMS");
            int first = claim(organizationId, KeySequenceKind.CONTROL);

            // Act
            int second = claim(organizationId, KeySequenceKind.CONTROL);
            int third = claim(organizationId, KeySequenceKind.CONTROL);

            // Assert
            assertEquals(1, first);
            assertEquals(2, second);
            assertEquals(3, third);
            assertEquals(Optional.of("ISMS"), readPrefix(organizationId, KeySequenceKind.CONTROL));
        }

        @Test
        @DisplayName("Every kind counts on its own and each gets its own default prefix")
        void kinds_countIndependently() {
            // Arrange and Act: two claims of the control kind, one of each other kind.
            claim(organizationId, KeySequenceKind.CONTROL);
            int control = claim(organizationId, KeySequenceKind.CONTROL);
            int vulnerability = claim(organizationId, KeySequenceKind.VULNERABILITY);
            int risk = claim(organizationId, KeySequenceKind.RISK);

            // Assert
            assertEquals(2, control);
            assertEquals(1, vulnerability);
            assertEquals(1, risk);
            assertEquals(Optional.of("KVE"), readPrefix(organizationId, KeySequenceKind.VULNERABILITY));
            assertEquals(Optional.of("KRSK"), readPrefix(organizationId, KeySequenceKind.RISK));
            assertEquals(3, rowCount(organizationId));
        }

        @Test
        @DisplayName("Organizations count independently")
        void organizations_countIndependently() {
            // Arrange: a second organization.
            UUID other = UUID.randomUUID();
            jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')",
                    other, "itest org " + other);
            try {
                claim(organizationId, KeySequenceKind.ASSET);
                claim(organizationId, KeySequenceKind.ASSET);

                // Act
                int otherNumber = claim(other, KeySequenceKind.ASSET);

                // Assert
                assertEquals(1, otherNumber);
                assertEquals(2, storedCounter(organizationId, KeySequenceKind.ASSET));
            } finally {
                jdbc.update("DELETE FROM shrine.organizations WHERE id = ?", other);
            }
        }

        @Test
        @DisplayName("Twenty threads claiming one kind get the numbers 1 to 20, each once")
        void concurrentClaims_ofOneKind_areDistinctAndGapless() throws Exception {
            // Arrange: twenty claimers of the evidence kind.
            List<KeySequenceKind> kinds = new ArrayList<>();
            for (int index = 0; index < CLAIMERS; index++) {
                kinds.add(KeySequenceKind.EVIDENCE);
            }

            // Act
            List<Integer> numbers = claimConcurrently(kinds);

            // Assert
            Set<Integer> expected = new HashSet<>();
            for (int number = 1; number <= CLAIMERS; number++) {
                expected.add(number);
            }
            assertEquals(CLAIMERS, numbers.size());
            assertEquals(expected, new HashSet<>(numbers));
            assertEquals(CLAIMERS, storedCounter(organizationId, KeySequenceKind.EVIDENCE));
        }

        @Test
        @DisplayName("Twenty threads claiming two kinds mixed get gapless numbers per kind")
        void concurrentClaims_ofTwoKinds_areGaplessPerKind() throws Exception {
            // Arrange: ten claimers of each kind, interleaved.
            List<KeySequenceKind> kinds = new ArrayList<>();
            for (int index = 0; index < CLAIMERS / 2; index++) {
                kinds.add(KeySequenceKind.CONTROL);
                kinds.add(KeySequenceKind.POLICY);
            }

            // Act
            List<Integer> numbers = claimConcurrently(kinds);

            // Assert: the numbers of each kind are 1 to 10, so every number appears exactly twice in all.
            Set<Integer> expected = new HashSet<>();
            for (int number = 1; number <= CLAIMERS / 2; number++) {
                expected.add(number);
            }
            assertEquals(expected, new HashSet<>(numbers));
            assertEquals(CLAIMERS, numbers.size());
            assertEquals(CLAIMERS / 2, storedCounter(organizationId, KeySequenceKind.CONTROL));
            assertEquals(CLAIMERS / 2, storedCounter(organizationId, KeySequenceKind.POLICY));
        }
    }

    @Nested
    @DisplayName("findPrefixByOrganizationIdAndKind")
    class FindPrefixByOrganizationIdAndKind {

        @Test
        @DisplayName("Without a row the answer is empty")
        void noRow_answersEmpty() {
            // Act
            Optional<String> prefix = readPrefix(organizationId, KeySequenceKind.VULNERABILITY);

            // Assert
            assertTrue(prefix.isEmpty());
        }

        @Test
        @DisplayName("With a row the answer is the saved prefix of that kind only")
        void withRow_answersThePrefixOfThatKind() {
            // Arrange
            savePrefix(organizationId, KeySequenceKind.VULNERABILITY, "KSE");

            // Act and Assert
            assertEquals(Optional.of("KSE"), readPrefix(organizationId, KeySequenceKind.VULNERABILITY));
            assertTrue(readPrefix(organizationId, KeySequenceKind.CONTROL).isEmpty());
        }
    }

    @Nested
    @DisplayName("upsertPrefix")
    class UpsertPrefix {

        @Test
        @DisplayName("Without a row it creates one with the prefix and counter 0")
        void noRow_createsTheRowWithCounterZero() {
            // Act
            String saved = savePrefix(organizationId, KeySequenceKind.RISK, "RSK");

            // Assert
            assertEquals("RSK", saved);
            assertEquals(0, storedCounter(organizationId, KeySequenceKind.RISK));
        }

        @Test
        @DisplayName("With a row it replaces the prefix and keeps the counter, and the next claim continues it")
        void existingRow_replacesThePrefixAndKeepsTheCounter() {
            // Arrange: three numbers handed out.
            claim(organizationId, KeySequenceKind.ASSET);
            claim(organizationId, KeySequenceKind.ASSET);
            claim(organizationId, KeySequenceKind.ASSET);

            // Act
            String saved = savePrefix(organizationId, KeySequenceKind.ASSET, "HW");
            int next = claim(organizationId, KeySequenceKind.ASSET);

            // Assert
            assertEquals("HW", saved);
            assertEquals(4, next);
            assertEquals(Optional.of("HW"), readPrefix(organizationId, KeySequenceKind.ASSET));
            assertEquals(1, rowCount(organizationId));
        }
    }
}

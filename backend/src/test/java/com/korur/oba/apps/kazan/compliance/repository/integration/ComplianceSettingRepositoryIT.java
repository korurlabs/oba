package com.korur.oba.apps.kazan.compliance.repository.integration;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.repository.ComplianceSettingRepository;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Purpose:
 * Raises the risk, asset and evidence key counters and sets their prefixes against the Flyway-migrated PostgreSQL
 * schema: a counter starts at 1 on the organization's first create, each counter is its own and leaves the control
 * counter alone, a new settings row carries the default prefixes, and the prefix checks refuse a malformed prefix.
 *
 * Bigger picture:
 * Keys such as KRSK-7 are what people and auditors quote, so a key must never be handed out twice and each register
 * must count on its own. Each test creates its own organization and removes it in the cleanup, and the row goes with
 * it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
class ComplianceSettingRepositoryIT extends ObaIntegrationTest {

    // The organization of this test; a fresh one per test keeps tests independent.
    private final UUID organizationId = UUID.randomUUID();

    // Repository under test.
    @Autowired
    private ComplianceSettingRepository settingRepository;

    // Inserts the organization and reads the control counter past the JPA layer.
    @Autowired
    private JdbcTemplate jdbc;

    // Runs each step in its own transaction, as a request would.
    @Autowired
    private PlatformTransactionManager transactionManager;

    /**
     * Purpose:
     * Inserts the organization the settings row of this test belongs to.
     *
     * Bigger picture:
     * The settings row references its organization by foreign key.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @BeforeEach
    void insertOrganization() {
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')",
                organizationId, "itest org " + organizationId);
    }

    /**
     * Purpose:
     * Deletes the organization of this test.
     *
     * Bigger picture:
     * The foreign key cascades, so its settings row goes with it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM shrine.organizations WHERE id = ?", organizationId);
    }

    /**
     * Purpose:
     * Runs an action in a new transaction and returns its result.
     *
     * Bigger picture:
     * The counter updates are modifying queries that need a transaction, and committing each one proves what the
     * database stored.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param action the work to run
     * @param <T> the type of the result
     * @return the result of the action
     */
    private <T> T inTransaction(Supplier<T> action) {
        return new TransactionTemplate(transactionManager).execute(status -> action.get());
    }

    @Nested
    @DisplayName("Handing out the next risk, asset and evidence key number")
    class KeyCounters {

        @Test
        @DisplayName("Each counter counts from 1, and the first number creates the settings row with the default prefixes")
        void firstAndSecondNumber_countFromOneWithTheDefaultPrefixes() {
            // Arrange: the organization has no settings row yet.

            // Act: two asset numbers, one risk number and one evidence number are taken.
            int firstAssetNumber = inTransaction(() ->
                    settingRepository.incrementAndGetAssetKeyCounter(organizationId));
            int secondAssetNumber = inTransaction(() ->
                    settingRepository.incrementAndGetAssetKeyCounter(organizationId));
            int firstRiskNumber = inTransaction(() -> settingRepository.incrementAndGetRiskKeyCounter(organizationId));
            int firstEvidenceNumber = inTransaction(() ->
                    settingRepository.incrementAndGetEvidenceKeyCounter(organizationId));

            // Assert: each register counts on its own from 1, and the new row carries the default prefixes.
            assertEquals(1, firstAssetNumber);
            assertEquals(2, secondAssetNumber);
            assertEquals(1, firstRiskNumber);
            assertEquals(1, firstEvidenceNumber);
            assertEquals(Optional.of("KAST"), settingRepository.findAssetKeyPrefixByOrganizationId(organizationId));
            assertEquals(Optional.of("KRSK"), settingRepository.findRiskKeyPrefixByOrganizationId(organizationId));
            assertEquals(Optional.of("KEVD"), settingRepository.findEvidenceKeyPrefixByOrganizationId(organizationId));
        }

        @Test
        @DisplayName("Numbering risks, assets and evidence leaves the control counter alone, so control keys keep no gaps")
        void riskAssetAndEvidenceNumbers_leaveTheControlCounterAlone() {
            // Arrange: the organization has no settings row yet.

            // Act: a risk, an asset and an evidence number are taken.
            inTransaction(() -> settingRepository.incrementAndGetRiskKeyCounter(organizationId));
            inTransaction(() -> settingRepository.incrementAndGetAssetKeyCounter(organizationId));
            inTransaction(() -> settingRepository.incrementAndGetEvidenceKeyCounter(organizationId));

            // Assert: the control counter is still 0.
            assertEquals(0, jdbc.queryForObject("SELECT control_key_counter FROM kazan.compliance_settings "
                    + "WHERE organization_id = ?", Integer.class, organizationId));
        }
    }

    @Nested
    @DisplayName("Choosing the prefixes of new risk, asset and evidence keys")
    class KeyPrefixes {

        @Test
        @DisplayName("A changed prefix of each register is stored and read back")
        void changedOnAnExistingRow_areReadBack() {
            // Arrange: the organization's settings row exists.
            inTransaction(() -> settingRepository.incrementAndGetRiskKeyCounter(organizationId));

            // Act: the admin changes all three prefixes.
            int riskRowsChanged = inTransaction(() -> settingRepository.updateRiskKeyPrefix(organizationId, "RISK"));
            int assetRowsChanged = inTransaction(() -> settingRepository.updateAssetKeyPrefix(organizationId, "AST"));
            int evidenceRowsChanged = inTransaction(() ->
                    settingRepository.updateEvidenceKeyPrefix(organizationId, "EVD"));

            // Assert: each update changed the one row, and the new prefixes are read back.
            assertEquals(1, riskRowsChanged);
            assertEquals(1, assetRowsChanged);
            assertEquals(1, evidenceRowsChanged);
            assertEquals(Optional.of("RISK"), settingRepository.findRiskKeyPrefixByOrganizationId(organizationId));
            assertEquals(Optional.of("AST"), settingRepository.findAssetKeyPrefixByOrganizationId(organizationId));
            assertEquals(Optional.of("EVD"), settingRepository.findEvidenceKeyPrefixByOrganizationId(organizationId));
        }

        @Test
        @DisplayName("Without a settings row there is no prefix and an update creates no row, so the caller falls back to the default")
        void withoutASettingsRow_areEmptyAndNotCreated() {
            // Arrange: the organization has no settings row.

            // Act: the prefix is read and an update is tried.
            Optional<String> riskKeyPrefix = settingRepository.findRiskKeyPrefixByOrganizationId(organizationId);
            int rowsChanged = inTransaction(() -> settingRepository.updateRiskKeyPrefix(organizationId, "RISK"));

            // Assert: no prefix is found and no row was changed.
            assertEquals(Optional.empty(), riskKeyPrefix);
            assertEquals(0, rowsChanged);
        }

        @Test
        @DisplayName("A lower-case, too short or digit-first prefix is refused by the database, even past the request validation")
        void notMatchingThePattern_isRefusedByTheDatabase() {
            // Arrange: the organization's settings row exists.
            inTransaction(() -> settingRepository.incrementAndGetRiskKeyCounter(organizationId));

            // Act and Assert: each malformed prefix is refused.
            assertThrows(DataIntegrityViolationException.class, () ->
                    inTransaction(() -> settingRepository.updateRiskKeyPrefix(organizationId, "risk")));
            assertThrows(DataIntegrityViolationException.class, () ->
                    inTransaction(() -> settingRepository.updateAssetKeyPrefix(organizationId, "B")));
            assertThrows(DataIntegrityViolationException.class, () ->
                    inTransaction(() -> settingRepository.updateEvidenceKeyPrefix(organizationId, "1BW")));
        }
    }
}

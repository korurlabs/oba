package com.korur.oba.apps.kazan.compliance.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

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
 * @updated 2026-12-06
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

    /**
     * Purpose:
     * Checks that each counter counts from 1 and that the first increment creates the row with the default prefixes.
     *
     * Bigger picture:
     * The first create of an organization has no settings row yet, so the increment must create it rather than fail.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void keyCounters_firstAndSecondIncrement_countFromOneWithTheDefaultPrefixes() {
        assertEquals(1, inTransaction(() -> settingRepository.incrementAndGetAssetKeyCounter(organizationId)));
        assertEquals(2, inTransaction(() -> settingRepository.incrementAndGetAssetKeyCounter(organizationId)));
        assertEquals(1, inTransaction(() -> settingRepository.incrementAndGetRiskKeyCounter(organizationId)));
        assertEquals(1, inTransaction(() -> settingRepository.incrementAndGetEvidenceKeyCounter(organizationId)));

        assertEquals(Optional.of("KAST"), settingRepository.findAssetKeyPrefixByOrganizationId(organizationId));
        assertEquals(Optional.of("KRSK"), settingRepository.findRiskKeyPrefixByOrganizationId(organizationId));
        assertEquals(Optional.of("KEVD"), settingRepository.findEvidenceKeyPrefixByOrganizationId(organizationId));
    }

    /**
     * Purpose:
     * Checks that a changed prefix of each register is stored and read back.
     *
     * Bigger picture:
     * An organization may choose its own prefixes for the keys of new risks, assets and evidence.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void keyPrefixes_updatedOnAnExistingRow_areReadBack() {
        inTransaction(() -> settingRepository.incrementAndGetRiskKeyCounter(organizationId));

        assertEquals(1, inTransaction(() -> settingRepository.updateRiskKeyPrefix(organizationId, "RISK")));
        assertEquals(1, inTransaction(() -> settingRepository.updateAssetKeyPrefix(organizationId, "AST")));
        assertEquals(1, inTransaction(() -> settingRepository.updateEvidenceKeyPrefix(organizationId, "EVD")));

        assertEquals(Optional.of("RISK"), settingRepository.findRiskKeyPrefixByOrganizationId(organizationId));
        assertEquals(Optional.of("AST"), settingRepository.findAssetKeyPrefixByOrganizationId(organizationId));
        assertEquals(Optional.of("EVD"), settingRepository.findEvidenceKeyPrefixByOrganizationId(organizationId));
    }

    /**
     * Purpose:
     * Checks that an organization without a settings row has no prefix and that a prefix update changes no row.
     *
     * Bigger picture:
     * The caller then falls back to the default prefix instead of creating a row from an update.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void keyPrefixes_withoutASettingsRow_areEmpty() {
        assertEquals(Optional.empty(), settingRepository.findRiskKeyPrefixByOrganizationId(organizationId));
        assertEquals(0, inTransaction(() -> settingRepository.updateRiskKeyPrefix(organizationId, "RISK")));
    }

    /**
     * Purpose:
     * Checks that raising the risk, asset and evidence counters leaves the control counter at 0.
     *
     * Bigger picture:
     * A shared counter would leave gaps in the control keys every time a risk, asset or evidence item is created.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void keyCounters_riskAssetAndEvidenceCreates_leaveTheControlCounterAlone() {
        inTransaction(() -> settingRepository.incrementAndGetRiskKeyCounter(organizationId));
        inTransaction(() -> settingRepository.incrementAndGetAssetKeyCounter(organizationId));
        inTransaction(() -> settingRepository.incrementAndGetEvidenceKeyCounter(organizationId));

        assertEquals(0, jdbc.queryForObject("SELECT control_key_counter FROM kazan.compliance_settings "
                + "WHERE organization_id = ?", Integer.class, organizationId));
    }

    /**
     * Purpose:
     * Checks that a lower-case, too short or digit-first prefix is refused.
     *
     * Bigger picture:
     * The database check keeps keys readable and unambiguous even if the request validation is bypassed.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void keyPrefix_notMatchingThePattern_isRefusedByTheDatabase() {
        inTransaction(() -> settingRepository.incrementAndGetRiskKeyCounter(organizationId));

        assertThrows(DataIntegrityViolationException.class, () ->
                inTransaction(() -> settingRepository.updateRiskKeyPrefix(organizationId, "risk")));
        assertThrows(DataIntegrityViolationException.class, () ->
                inTransaction(() -> settingRepository.updateAssetKeyPrefix(organizationId, "B")));
        assertThrows(DataIntegrityViolationException.class, () ->
                inTransaction(() -> settingRepository.updateEvidenceKeyPrefix(organizationId, "1BW")));
    }
}

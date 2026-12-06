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
 * Raises the risk, asset and evidence key counters and sets their prefixes against the
 * Flyway-migrated PostgreSQL schema: a counter starts at 1 on the organization's first
 * create, each counter is its own and leaves the control counter alone, a new settings
 * row carries the default prefixes, and the prefix checks refuse a malformed prefix.
 *
 * Each test creates its own organization and removes it in the cleanup (the row goes with it).
 */
class ComplianceSettingRepositoryIT extends ObaIntegrationTest {

    private final UUID organizationId = UUID.randomUUID();

    @Autowired
    private ComplianceSettingRepository settingRepository;

    @Autowired
    private JdbcTemplate jdbc;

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

    private <T> T inTransaction(Supplier<T> action) {
        return new TransactionTemplate(transactionManager).execute(status -> action.get());
    }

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

    @Test
    void keyPrefixes_withoutASettingsRow_areEmpty() {
        assertEquals(Optional.empty(), settingRepository.findRiskKeyPrefixByOrganizationId(organizationId));
        assertEquals(0, inTransaction(() -> settingRepository.updateRiskKeyPrefix(organizationId, "RISK")));
    }

    @Test
    void keyCounters_riskAssetAndEvidenceCreates_leaveTheControlCounterAlone() {
        inTransaction(() -> settingRepository.incrementAndGetRiskKeyCounter(organizationId));
        inTransaction(() -> settingRepository.incrementAndGetAssetKeyCounter(organizationId));
        inTransaction(() -> settingRepository.incrementAndGetEvidenceKeyCounter(organizationId));

        assertEquals(0, jdbc.queryForObject("SELECT control_key_counter FROM kazan.compliance_settings "
                + "WHERE organization_id = ?", Integer.class, organizationId));
    }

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

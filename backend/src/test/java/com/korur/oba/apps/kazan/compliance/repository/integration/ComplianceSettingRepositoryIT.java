package com.korur.oba.apps.kazan.compliance.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
 * create, each counter is its own, and a new settings row carries the default prefixes.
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

        assertEquals(Optional.of("BM"), settingRepository.findAssetKeyPrefixByOrganizationId(organizationId));
        assertEquals(Optional.of("RSK"), settingRepository.findRiskKeyPrefixByOrganizationId(organizationId));
        assertEquals(Optional.of("BW"), settingRepository.findEvidenceKeyPrefixByOrganizationId(organizationId));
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
}

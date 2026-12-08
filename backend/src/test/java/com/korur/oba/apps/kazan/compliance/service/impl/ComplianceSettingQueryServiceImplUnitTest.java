package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceSettingResponse;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceSettingMapper;
import com.korur.oba.apps.kazan.keysequence.enums.KeySequenceKind;
import com.korur.oba.apps.kazan.keysequence.service.KeySequenceQueryService;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins the settings reads: each response field carries the prefix in force of its own key kind, the default one when
 * the organization never saved a prefix.
 *
 * Bigger picture:
 * Every new control, risk, asset, evidence item and policy takes its key from these prefixes, so the settings screen
 * must show exactly the prefix the next key of each kind will use.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Compliance settings reads")
class ComplianceSettingQueryServiceImplUnitTest {

    // The organization whose settings every test reads.
    private final UUID organizationId = UUID.randomUUID();

    // Reads the prefix in force of each key kind.
    @Mock
    private KeySequenceQueryService keySequenceQueryService;

    // The service under test, built with the real generated mapper.
    private ComplianceSettingQueryServiceImpl service;

    /**
     * Purpose:
     * Builds the service with the mocked key sequence reads and the real settings mapper.
     *
     * Bigger picture:
     * The real mapper keeps the test honest about which kind's prefix lands in which response field.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-08
     */
    @BeforeEach
    void setUp() {
        service = new ComplianceSettingQueryServiceImpl(keySequenceQueryService,
                Mappers.getMapper(ComplianceSettingMapper.class), new LoggingService());
    }

    /**
     * Purpose:
     * Lets the key sequence reads answer the given prefixes in force, one per kind.
     *
     * Bigger picture:
     * Each test states what the organization's key sequences hold.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param control the control prefix in force
     * @param risk the risk prefix in force
     * @param asset the asset prefix in force
     * @param evidence the evidence prefix in force
     * @param policy the policy prefix in force
     */
    private void prefixesInForce(String control, String risk, String asset, String evidence, String policy) {
        when(keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.CONTROL)).thenReturn(control);
        when(keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.RISK)).thenReturn(risk);
        when(keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.ASSET)).thenReturn(asset);
        when(keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.EVIDENCE)).thenReturn(evidence);
        when(keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.POLICY)).thenReturn(policy);
    }

    @Nested
    @DisplayName("Reading the settings screen")
    class GetComplianceSetting {

        @Test
        @DisplayName("An organization that never saved its settings sees the default prefix of every register")
        void getComplianceSetting_noSavedPrefixes_answersTheDefaults() {
            // Arrange: every kind reads its default prefix.
            prefixesInForce("KCTL", "KRSK", "KAST", "KEVD", "KPOL");

            // Act: the settings screen reads the prefixes.
            ComplianceSettingResponse settings = service.getComplianceSetting(organizationId);

            // Assert: every register shows its default prefix.
            assertThat(settings).isEqualTo(new ComplianceSettingResponse("KCTL", "KRSK", "KAST", "KEVD", "KPOL"));
        }

        @Test
        @DisplayName("An organization that saved its prefixes sees each one in the field of its own register")
        void getComplianceSetting_savedPrefixes_answersEachInItsOwnField() {
            // Arrange: every kind reads a distinct saved prefix.
            prefixesInForce("ISMS", "RISK", "AST", "EVD", "POLY");

            // Act: the settings screen reads the prefixes.
            ComplianceSettingResponse settings = service.getComplianceSetting(organizationId);

            // Assert: every register shows its own saved prefix.
            assertThat(settings).isEqualTo(new ComplianceSettingResponse("ISMS", "RISK", "AST", "EVD", "POLY"));
        }
    }
}

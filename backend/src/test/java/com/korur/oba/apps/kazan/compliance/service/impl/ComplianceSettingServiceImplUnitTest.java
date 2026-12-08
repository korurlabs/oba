package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceSettingUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceSettingResponse;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceSettingMapper;
import com.korur.oba.apps.kazan.keysequence.enums.KeySequenceKind;
import com.korur.oba.apps.kazan.keysequence.service.KeySequenceQueryService;
import com.korur.oba.apps.kazan.keysequence.service.KeySequenceService;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Pins the settings writes: the control prefix is always saved, the risk, asset, evidence and policy prefixes are
 * saved only when given, each under its own key kind, and the answer reads every prefix back.
 *
 * Bigger picture:
 * Keys such as KRSK-7 are cited in audits, so an update that leaves a prefix out must not change the keys of items
 * created later, and a prefix must land on its own kind and never on another register.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Compliance settings writes")
class ComplianceSettingServiceImplUnitTest {

    // The organization whose settings every test writes.
    private final UUID organizationId = UUID.randomUUID();

    // The admin who saves the settings.
    private final User user = User.builder().id(UUID.randomUUID()).build();

    // Saves the prefix of each key kind.
    @Mock
    private KeySequenceService keySequenceService;

    // Reads back the prefix in force of each key kind.
    @Mock
    private KeySequenceQueryService keySequenceQueryService;

    // Records each settings change.
    @Mock
    private LoggingService loggingService;

    // The service under test, built with the real generated mapper.
    private ComplianceSettingServiceImpl service;

    /**
     * Purpose:
     * Builds the service with the mocked key sequence services, the real settings mapper and the mocked logger.
     *
     * Bigger picture:
     * The real mapper keeps the test honest about which prefix lands in which response field.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-08
     */
    @BeforeEach
    void setUp() {
        service = new ComplianceSettingServiceImpl(keySequenceService, keySequenceQueryService,
                Mappers.getMapper(ComplianceSettingMapper.class), loggingService);
    }

    /**
     * Purpose:
     * Lets the key sequence reads answer the given prefixes in force, one per kind.
     *
     * Bigger picture:
     * Every update answers the prefixes read back after the save, so each test states what the reads return.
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
    @DisplayName("Saving the settings screen")
    class UpdateComplianceSetting {

        @Test
        @DisplayName("Saving only the control prefix keeps the other keys unchanged and shows their defaults")
        void updateComplianceSetting_onlyControlPrefix_savesNoOtherPrefixAndAnswersDefaults() {
            // Arrange: after the save the control prefix reads ISMS and the others their defaults.
            prefixesInForce("ISMS", "KRSK", "KAST", "KEVD", "KPOL");

            // Act: the admin saves only the control prefix.
            ComplianceSettingResponse settings = service.updateComplianceSetting(user, organizationId,
                    new ComplianceSettingUpdateRequest("ISMS", null, null, null, null));

            // Assert: the answer shows the defaults for the rest, and only the control prefix was saved.
            assertThat(settings).isEqualTo(new ComplianceSettingResponse("ISMS", "KRSK", "KAST", "KEVD", "KPOL"));
            verify(keySequenceService).setPrefix(user, organizationId, KeySequenceKind.CONTROL, "ISMS");
            verify(keySequenceService, never()).setPrefix(any(), any(), eq(KeySequenceKind.RISK), anyString());
            verify(keySequenceService, never()).setPrefix(any(), any(), eq(KeySequenceKind.ASSET), anyString());
            verify(keySequenceService, never()).setPrefix(any(), any(), eq(KeySequenceKind.EVIDENCE), anyString());
            verify(keySequenceService, never()).setPrefix(any(), any(), eq(KeySequenceKind.POLICY), anyString());
        }

        @Test
        @DisplayName("Saving every prefix saves each under its own kind and shows the new values")
        void updateComplianceSetting_everyPrefix_savesEachKindAndAnswersReadBack() {
            // Arrange: after the save every kind reads its new prefix.
            prefixesInForce("ISMS", "RISK", "AST", "EVD", "POLY");

            // Act: the admin saves all five prefixes.
            ComplianceSettingResponse settings = service.updateComplianceSetting(user, organizationId,
                    new ComplianceSettingUpdateRequest("ISMS", "RISK", "AST", "EVD", "POLY"));

            // Assert: the answer shows the new prefixes, each saved under its own kind, the control prefix first.
            assertThat(settings).isEqualTo(new ComplianceSettingResponse("ISMS", "RISK", "AST", "EVD", "POLY"));
            InOrder writeOrder = inOrder(keySequenceService);
            writeOrder.verify(keySequenceService).setPrefix(user, organizationId, KeySequenceKind.CONTROL, "ISMS");
            writeOrder.verify(keySequenceService).setPrefix(user, organizationId, KeySequenceKind.RISK, "RISK");
            writeOrder.verify(keySequenceService).setPrefix(user, organizationId, KeySequenceKind.ASSET, "AST");
            writeOrder.verify(keySequenceService).setPrefix(user, organizationId, KeySequenceKind.EVIDENCE, "EVD");
            writeOrder.verify(keySequenceService).setPrefix(user, organizationId, KeySequenceKind.POLICY, "POLY");
        }

        @Test
        @DisplayName("Renaming only the asset keys leaves the risk, evidence and policy keys as they were")
        void updateComplianceSetting_onlyAssetPrefix_savesOnlyThatKind() {
            // Arrange: after the save the asset prefix reads AST.
            prefixesInForce("ISMS", "KRSK", "AST", "KEVD", "KPOL");

            // Act: the admin saves the control prefix and a new asset prefix.
            ComplianceSettingResponse settings = service.updateComplianceSetting(user, organizationId,
                    new ComplianceSettingUpdateRequest("ISMS", null, "AST", null, null));

            // Assert: only the asset prefix was saved besides the control one, and the answer shows it.
            assertThat(settings.assetKeyPrefix()).isEqualTo("AST");
            verify(keySequenceService).setPrefix(user, organizationId, KeySequenceKind.ASSET, "AST");
            verify(keySequenceService, never()).setPrefix(any(), any(), eq(KeySequenceKind.RISK), anyString());
            verify(keySequenceService, never()).setPrefix(any(), any(), eq(KeySequenceKind.EVIDENCE), anyString());
            verify(keySequenceService, never()).setPrefix(any(), any(), eq(KeySequenceKind.POLICY), anyString());
        }

        @Test
        @DisplayName("Renaming only the policy keys leaves the risk, asset and evidence keys as they were")
        void updateComplianceSetting_onlyPolicyPrefix_savesOnlyThatKind() {
            // Arrange: after the save the policy prefix reads POLY.
            prefixesInForce("ISMS", "KRSK", "KAST", "KEVD", "POLY");

            // Act: the admin saves the control prefix and a new policy prefix.
            ComplianceSettingResponse settings = service.updateComplianceSetting(user, organizationId,
                    new ComplianceSettingUpdateRequest("ISMS", null, null, null, "POLY"));

            // Assert: only the policy prefix was saved besides the control one, and the answer shows it.
            assertThat(settings.policyKeyPrefix()).isEqualTo("POLY");
            verify(keySequenceService).setPrefix(user, organizationId, KeySequenceKind.POLICY, "POLY");
            verify(keySequenceService, never()).setPrefix(any(), any(), eq(KeySequenceKind.RISK), anyString());
            verify(keySequenceService, never()).setPrefix(any(), any(), eq(KeySequenceKind.ASSET), anyString());
            verify(keySequenceService, never()).setPrefix(any(), any(), eq(KeySequenceKind.EVIDENCE), anyString());
        }
    }
}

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
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceSettingUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceSettingResponse;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceSettingMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceSettingRepository;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Pins the settings writes: each register counter comes from its own atomic upsert, the control prefix is always
 * upserted, the risk, asset, evidence and policy prefixes are written only when given, and the answer reads every
 * prefix back, with the default for a prefix never saved.
 *
 * Bigger picture:
 * Keys such as KRSK-7 are cited in audits, so numbers must never repeat under concurrent creates, and an update that
 * leaves a prefix out must not change the keys of items created later.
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

    // The settings rows with their counter and prefix upserts.
    @Mock
    private ComplianceSettingRepository settingRepository;

    // Records each settings change.
    @Mock
    private LoggingService loggingService;

    // The service under test, built with the real generated mapper.
    private ComplianceSettingServiceImpl service;

    /**
     * Purpose:
     * Builds the service with the mocked repository, the real settings mapper and the mocked logger.
     *
     * Bigger picture:
     * The real mapper keeps the test honest about which saved prefix lands in which response field.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @BeforeEach
    void setUp() {
        service = new ComplianceSettingServiceImpl(settingRepository, Mappers.getMapper(ComplianceSettingMapper.class),
                loggingService);
    }

    /**
     * Purpose:
     * Lets the control prefix upsert answer the saved ISMS prefix.
     *
     * Bigger picture:
     * Every update writes the control prefix first, so the update tests can focus on the optional prefixes.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    private void theControlPrefixSavesAsIsms() {
        lenient().when(settingRepository.findControlKeyPrefixByOrganizationId(organizationId))
                .thenReturn(Optional.empty());
        lenient().when(settingRepository.upsertControlKeyPrefix(organizationId, "ISMS", user.getId()))
                .thenReturn("ISMS");
    }

    @Nested
    @DisplayName("Numbering a new control")
    class NextControlNumber {

        @Test
        @DisplayName("A new control takes its number from the control counter, so concurrent creates never share one")
        void controlCounterUpsert_givesTheNextNumber() {
            // Arrange: the control counter upsert answers 1.
            when(settingRepository.incrementAndGetControlKeyCounter(organizationId)).thenReturn(1);

            // Act: a control create asks for its number.
            int controlNumber = service.nextControlNumber(organizationId);

            // Assert: the number comes from the control counter.
            assertThat(controlNumber).isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("Numbering a new risk")
    class NextRiskNumber {

        @Test
        @DisplayName("A new risk takes its number from the risk counter, not from another register")
        void riskCounterUpsert_givesTheNextNumber() {
            // Arrange: the risk counter upsert answers 2.
            when(settingRepository.incrementAndGetRiskKeyCounter(organizationId)).thenReturn(2);

            // Act: a risk create asks for its number.
            int riskNumber = service.nextRiskNumber(organizationId);

            // Assert: the number comes from the risk counter.
            assertThat(riskNumber).isEqualTo(2);
        }
    }

    @Nested
    @DisplayName("Numbering a new asset")
    class NextAssetNumber {

        @Test
        @DisplayName("A new asset takes its number from the asset counter, not from another register")
        void assetCounterUpsert_givesTheNextNumber() {
            // Arrange: the asset counter upsert answers 3.
            when(settingRepository.incrementAndGetAssetKeyCounter(organizationId)).thenReturn(3);

            // Act: an asset create asks for its number.
            int assetNumber = service.nextAssetNumber(organizationId);

            // Assert: the number comes from the asset counter.
            assertThat(assetNumber).isEqualTo(3);
        }
    }

    @Nested
    @DisplayName("Numbering new evidence")
    class NextEvidenceNumber {

        @Test
        @DisplayName("New evidence takes its number from the evidence counter, not from another register")
        void evidenceCounterUpsert_givesTheNextNumber() {
            // Arrange: the evidence counter upsert answers 4.
            when(settingRepository.incrementAndGetEvidenceKeyCounter(organizationId)).thenReturn(4);

            // Act: an evidence create asks for its number.
            int evidenceNumber = service.nextEvidenceNumber(organizationId);

            // Assert: the number comes from the evidence counter.
            assertThat(evidenceNumber).isEqualTo(4);
        }
    }

    @Nested
    @DisplayName("Numbering a new policy")
    class NextPolicyNumber {

        @Test
        @DisplayName("A new policy takes its number from the policy counter, not from another register")
        void policyCounterUpsert_givesTheNextNumber() {
            // Arrange: the policy counter upsert answers 5.
            when(settingRepository.incrementAndGetPolicyKeyCounter(organizationId)).thenReturn(5);

            // Act: a policy create asks for its number.
            int policyNumber = service.nextPolicyNumber(organizationId);

            // Assert: the number comes from the policy counter.
            assertThat(policyNumber).isEqualTo(5);
        }
    }

    @Nested
    @DisplayName("Saving the settings screen")
    class UpdateComplianceSetting {

        @Test
        @DisplayName("Saving only the control prefix keeps the other keys unchanged and shows their defaults")
        void onlyTheControlPrefix_writesNoOtherPrefixAndAnswersTheDefaults() {
            // Arrange: the control prefix saves as ISMS and nothing else was ever saved.
            theControlPrefixSavesAsIsms();

            // Act: the admin saves only the control prefix.
            ComplianceSettingResponse settings = service.updateComplianceSetting(user, organizationId,
                    new ComplianceSettingUpdateRequest("ISMS", null, null, null, null));

            // Assert: the answer shows the defaults for the rest, and no other prefix was written.
            assertThat(settings).isEqualTo(new ComplianceSettingResponse("ISMS", "KRSK", "KAST", "KEVD", "KPOL"));
            verify(settingRepository, never()).updateRiskKeyPrefix(any(), anyString());
            verify(settingRepository, never()).updateAssetKeyPrefix(any(), anyString());
            verify(settingRepository, never()).updateEvidenceKeyPrefix(any(), anyString());
            verify(settingRepository, never()).updatePolicyKeyPrefix(any(), anyString());
        }

        @Test
        @DisplayName("Saving every prefix writes them after the control row exists and shows the new values")
        void everyPrefix_isWrittenAfterTheControlUpsertAndReadBack() {
            // Arrange: the control prefix saves, and each optional prefix reads its old value, then its new one.
            theControlPrefixSavesAsIsms();
            when(settingRepository.findRiskKeyPrefixByOrganizationId(organizationId))
                    .thenReturn(Optional.of("KRSK"), Optional.of("RISK"));
            when(settingRepository.findAssetKeyPrefixByOrganizationId(organizationId))
                    .thenReturn(Optional.of("KAST"), Optional.of("AST"));
            when(settingRepository.findEvidenceKeyPrefixByOrganizationId(organizationId))
                    .thenReturn(Optional.of("KEVD"), Optional.of("EVD"));
            when(settingRepository.findPolicyKeyPrefixByOrganizationId(organizationId))
                    .thenReturn(Optional.of("KPOL"), Optional.of("POLY"));

            // Act: the admin saves all five prefixes.
            ComplianceSettingResponse settings = service.updateComplianceSetting(user, organizationId,
                    new ComplianceSettingUpdateRequest("ISMS", "RISK", "AST", "EVD", "POLY"));

            // Assert: the answer shows the new prefixes, written after the control upsert created the row.
            assertThat(settings).isEqualTo(new ComplianceSettingResponse("ISMS", "RISK", "AST", "EVD", "POLY"));
            InOrder writeOrder = inOrder(settingRepository);
            writeOrder.verify(settingRepository).upsertControlKeyPrefix(organizationId, "ISMS", user.getId());
            writeOrder.verify(settingRepository).updateRiskKeyPrefix(organizationId, "RISK");
            writeOrder.verify(settingRepository).updateAssetKeyPrefix(organizationId, "AST");
            writeOrder.verify(settingRepository).updateEvidenceKeyPrefix(organizationId, "EVD");
            writeOrder.verify(settingRepository).updatePolicyKeyPrefix(organizationId, "POLY");
        }

        @Test
        @DisplayName("Renaming only the asset keys leaves the risk, evidence and policy keys as they were")
        void oneOptionalPrefix_writesOnlyThatOne() {
            // Arrange: the control prefix saves, and the asset prefix reads empty before and AST after.
            theControlPrefixSavesAsIsms();
            when(settingRepository.findAssetKeyPrefixByOrganizationId(organizationId))
                    .thenReturn(Optional.empty(), Optional.of("AST"));

            // Act: the admin saves the control prefix and a new asset prefix.
            ComplianceSettingResponse settings = service.updateComplianceSetting(user, organizationId,
                    new ComplianceSettingUpdateRequest("ISMS", null, "AST", null, null));

            // Assert: only the asset prefix was written, and the answer shows it.
            assertThat(settings.assetKeyPrefix()).isEqualTo("AST");
            verify(settingRepository).updateAssetKeyPrefix(organizationId, "AST");
            verify(settingRepository, never()).updateRiskKeyPrefix(any(), anyString());
            verify(settingRepository, never()).updateEvidenceKeyPrefix(any(), anyString());
            verify(settingRepository, never()).updatePolicyKeyPrefix(any(), anyString());
        }

        @Test
        @DisplayName("Renaming only the policy keys leaves the risk, asset and evidence keys as they were")
        void onlyThePolicyPrefix_writesOnlyThatOne() {
            // Arrange: the control prefix saves, and the policy prefix reads empty before and POLY after.
            theControlPrefixSavesAsIsms();
            when(settingRepository.findPolicyKeyPrefixByOrganizationId(organizationId))
                    .thenReturn(Optional.empty(), Optional.of("POLY"));

            // Act: the admin saves the control prefix and a new policy prefix.
            ComplianceSettingResponse settings = service.updateComplianceSetting(user, organizationId,
                    new ComplianceSettingUpdateRequest("ISMS", null, null, null, "POLY"));

            // Assert: only the policy prefix was written, and the answer shows it.
            assertThat(settings.policyKeyPrefix()).isEqualTo("POLY");
            verify(settingRepository).updatePolicyKeyPrefix(organizationId, "POLY");
            verify(settingRepository, never()).updateRiskKeyPrefix(any(), anyString());
            verify(settingRepository, never()).updateAssetKeyPrefix(any(), anyString());
            verify(settingRepository, never()).updateEvidenceKeyPrefix(any(), anyString());
        }
    }
}

package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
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
 * The settings writes: each counter comes from its own atomic upsert, the control
 * prefix is always upserted, the risk, asset and evidence prefixes are written only
 * when given, and the answer reads every prefix back, with the defaults for prefixes
 * never saved.
 */
@ExtendWith(MockitoExtension.class)
class ComplianceSettingServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final User user = User.builder().id(UUID.randomUUID()).build();

    @Mock
    private ComplianceSettingRepository settingRepository;

    @Mock
    private LoggingService loggingService;

    private ComplianceSettingServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ComplianceSettingServiceImpl(settingRepository, Mappers.getMapper(ComplianceSettingMapper.class),
                loggingService);
    }

    @Nested
    class Counters {

        @Test
        void eachCounter_comesFromItsOwnUpsert() {
            when(settingRepository.incrementAndGetControlKeyCounter(organizationId)).thenReturn(1);
            when(settingRepository.incrementAndGetRiskKeyCounter(organizationId)).thenReturn(2);
            when(settingRepository.incrementAndGetAssetKeyCounter(organizationId)).thenReturn(3);
            when(settingRepository.incrementAndGetEvidenceKeyCounter(organizationId)).thenReturn(4);

            assertThat(service.nextControlNumber(organizationId)).isEqualTo(1);
            assertThat(service.nextRiskNumber(organizationId)).isEqualTo(2);
            assertThat(service.nextAssetNumber(organizationId)).isEqualTo(3);
            assertThat(service.nextEvidenceNumber(organizationId)).isEqualTo(4);
        }
    }

    @Nested
    class UpdateComplianceSetting {

        @BeforeEach
        void controlPrefixSaves() {
            lenient().when(settingRepository.findControlKeyPrefixByOrganizationId(organizationId))
                    .thenReturn(Optional.empty());
            lenient().when(settingRepository.upsertControlKeyPrefix(organizationId, "ISMS", user.getId()))
                    .thenReturn("ISMS");
        }

        @Test
        void onlyTheControlPrefix_writesNoOtherPrefixAndAnswersTheDefaults() {
            ComplianceSettingResponse response = service.updateComplianceSetting(user, organizationId,
                    new ComplianceSettingUpdateRequest("ISMS", null, null, null));

            assertThat(response).isEqualTo(new ComplianceSettingResponse("ISMS", "KRSK", "KAST", "KEVD"));
            verify(settingRepository, never()).updateRiskKeyPrefix(any(), anyString());
            verify(settingRepository, never()).updateAssetKeyPrefix(any(), anyString());
            verify(settingRepository, never()).updateEvidenceKeyPrefix(any(), anyString());
        }

        @Test
        void everyPrefix_isWrittenAfterTheControlUpsertAndReadBack() {
            when(settingRepository.findRiskKeyPrefixByOrganizationId(organizationId))
                    .thenReturn(Optional.of("KRSK"), Optional.of("RISK"));
            when(settingRepository.findAssetKeyPrefixByOrganizationId(organizationId))
                    .thenReturn(Optional.of("KAST"), Optional.of("AST"));
            when(settingRepository.findEvidenceKeyPrefixByOrganizationId(organizationId))
                    .thenReturn(Optional.of("KEVD"), Optional.of("EVD"));

            ComplianceSettingResponse response = service.updateComplianceSetting(user, organizationId,
                    new ComplianceSettingUpdateRequest("ISMS", "RISK", "AST", "EVD"));

            assertThat(response).isEqualTo(new ComplianceSettingResponse("ISMS", "RISK", "AST", "EVD"));
            InOrder order = inOrder(settingRepository);
            order.verify(settingRepository).upsertControlKeyPrefix(organizationId, "ISMS", user.getId());
            order.verify(settingRepository).updateRiskKeyPrefix(organizationId, "RISK");
            order.verify(settingRepository).updateAssetKeyPrefix(organizationId, "AST");
            order.verify(settingRepository).updateEvidenceKeyPrefix(organizationId, "EVD");
        }

        @Test
        void oneOptionalPrefix_writesOnlyThatOne() {
            when(settingRepository.findAssetKeyPrefixByOrganizationId(organizationId))
                    .thenReturn(Optional.empty(), Optional.of("AST"));

            ComplianceSettingResponse response = service.updateComplianceSetting(user, organizationId,
                    new ComplianceSettingUpdateRequest("ISMS", null, "AST", null));

            assertThat(response.assetKeyPrefix()).isEqualTo("AST");
            verify(settingRepository).updateAssetKeyPrefix(organizationId, "AST");
            verify(settingRepository, never()).updateRiskKeyPrefix(any(), anyString());
            verify(settingRepository, never()).updateEvidenceKeyPrefix(any(), anyString());
        }
    }
}

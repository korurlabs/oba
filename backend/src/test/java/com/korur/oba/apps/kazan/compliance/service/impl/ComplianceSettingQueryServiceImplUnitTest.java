package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceSettingResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceSetting;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceSettingMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceSettingRepository;

/**
 * The settings reads: a saved row answers its prefixes, and an organization without a
 * row answers the defaults (KCTL, RSK, BM, BW) without writing one.
 */
@ExtendWith(MockitoExtension.class)
class ComplianceSettingQueryServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private ComplianceSettingRepository settingRepository;

    private ComplianceSettingQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ComplianceSettingQueryServiceImpl(settingRepository,
                Mappers.getMapper(ComplianceSettingMapper.class));
    }

    @Test
    void noRow_answersTheDefaults() {
        when(settingRepository.findById(organizationId)).thenReturn(Optional.empty());

        assertThat(service.getComplianceSetting(organizationId))
                .isEqualTo(new ComplianceSettingResponse("KCTL", "KRSK", "KAST", "KEVD"));
        assertThat(service.getControlKeyPrefix(organizationId)).isEqualTo("KCTL");
        assertThat(service.getRiskKeyPrefix(organizationId)).isEqualTo("KRSK");
        assertThat(service.getAssetKeyPrefix(organizationId)).isEqualTo("KAST");
        assertThat(service.getEvidenceKeyPrefix(organizationId)).isEqualTo("KEVD");
    }

    @Test
    void savedRow_answersItsPrefixes() {
        ComplianceSetting setting = ComplianceSetting.builder().organizationId(organizationId)
                .controlKeyPrefix("ISMS").riskKeyPrefix("RISK").assetKeyPrefix("AST").evidenceKeyPrefix("EVD")
                .build();
        when(settingRepository.findById(organizationId)).thenReturn(Optional.of(setting));

        assertThat(service.getComplianceSetting(organizationId))
                .isEqualTo(new ComplianceSettingResponse("ISMS", "RISK", "AST", "EVD"));
        assertThat(service.getControlKeyPrefix(organizationId)).isEqualTo("ISMS");
        assertThat(service.getRiskKeyPrefix(organizationId)).isEqualTo("RISK");
        assertThat(service.getAssetKeyPrefix(organizationId)).isEqualTo("AST");
        assertThat(service.getEvidenceKeyPrefix(organizationId)).isEqualTo("EVD");
    }
}

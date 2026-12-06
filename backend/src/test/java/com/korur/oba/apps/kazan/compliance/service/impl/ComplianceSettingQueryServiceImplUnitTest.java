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
 * Purpose:
 * Pins the settings reads: a saved row answers its own key prefixes, and an organization without a row answers the
 * defaults KCTL, KRSK, KAST and KEVD.
 *
 * Bigger picture:
 * Every new control, risk, asset and evidence item takes its key from these prefixes, so a read must never fail or
 * write a row just because an organization has not saved its settings yet.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
class ComplianceSettingQueryServiceImplUnitTest {

    // The organization whose settings every test reads.
    private final UUID organizationId = UUID.randomUUID();

    // The settings rows, keyed by organization ID.
    @Mock
    private ComplianceSettingRepository settingRepository;

    // The service under test, built with the real generated mapper.
    private ComplianceSettingQueryServiceImpl service;

    /**
     * Purpose:
     * Builds the service with the mocked repository and the real settings mapper.
     *
     * Bigger picture:
     * The real mapper keeps the test honest about which entity field lands in which response field.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @BeforeEach
    void setUp() {
        service = new ComplianceSettingQueryServiceImpl(settingRepository,
                Mappers.getMapper(ComplianceSettingMapper.class));
    }

    /**
     * Purpose:
     * Pins that an organization without a settings row reads the default prefix of every register.
     *
     * Bigger picture:
     * A new organization creates its first items before anyone opens the settings, and they still need keys.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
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

    /**
     * Purpose:
     * Pins that a saved row answers its own four prefixes, both in the response and in each single getter.
     *
     * Bigger picture:
     * The single getters feed the key of each new item, so they must agree with what the settings screen shows.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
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

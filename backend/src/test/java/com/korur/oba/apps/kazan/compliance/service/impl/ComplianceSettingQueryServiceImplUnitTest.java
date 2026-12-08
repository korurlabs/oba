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
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceSettingResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceSetting;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceSettingMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceSettingRepository;
import com.korur.oba.dojo.logging.service.LoggingService;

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
 * @updated 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Compliance settings reads")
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
     * @updated 2026-12-07
     */
    @BeforeEach
    void setUp() {
        service = new ComplianceSettingQueryServiceImpl(settingRepository,
                Mappers.getMapper(ComplianceSettingMapper.class), new LoggingService());
    }

    /**
     * Purpose:
     * Makes the organization one that never saved its settings.
     *
     * Bigger picture:
     * A new organization creates its first items before anyone opens the settings.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    private void anOrganizationWithoutSavedSettings() {
        when(settingRepository.findById(organizationId)).thenReturn(Optional.empty());
    }

    /**
     * Purpose:
     * Makes the organization one that saved the prefixes ISMS, RISK, AST and EVD.
     *
     * Bigger picture:
     * Each test of a saved row checks that its own prefix comes back, not a default.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    private void anOrganizationWithSavedPrefixes() {
        ComplianceSetting setting = ComplianceSetting.builder().organizationId(organizationId)
                .controlKeyPrefix("ISMS").riskKeyPrefix("RISK").assetKeyPrefix("AST").evidenceKeyPrefix("EVD")
                .build();
        when(settingRepository.findById(organizationId)).thenReturn(Optional.of(setting));
    }

    @Nested
    @DisplayName("Reading the settings screen")
    class GetComplianceSetting {

        @Test
        @DisplayName("An organization that never saved its settings sees the default prefix of every register")
        void noSavedSettings_answersTheDefaults() {
            // Arrange: the organization never saved its settings.
            anOrganizationWithoutSavedSettings();

            // Act: the settings screen reads the prefixes.
            ComplianceSettingResponse settings = service.getComplianceSetting(organizationId);

            // Assert: every register shows its default prefix.
            assertThat(settings).isEqualTo(new ComplianceSettingResponse("KCTL", "KRSK", "KAST", "KEVD"));
        }

        @Test
        @DisplayName("An organization that saved its settings sees its own four prefixes")
        void savedSettings_answersTheSavedPrefixes() {
            // Arrange: the organization saved its own prefixes.
            anOrganizationWithSavedPrefixes();

            // Act: the settings screen reads the prefixes.
            ComplianceSettingResponse settings = service.getComplianceSetting(organizationId);

            // Assert: every register shows the saved prefix.
            assertThat(settings).isEqualTo(new ComplianceSettingResponse("ISMS", "RISK", "AST", "EVD"));
        }
    }

    @Nested
    @DisplayName("Reading the control key prefix")
    class GetControlKeyPrefix {

        @Test
        @DisplayName("Without saved settings a new control is keyed with KCTL")
        void noSavedSettings_answersKctl() {
            // Arrange: the organization never saved its settings.
            anOrganizationWithoutSavedSettings();

            // Act: a control create asks for the prefix.
            String controlKeyPrefix = service.getControlKeyPrefix(organizationId);

            // Assert: the default prefix comes back.
            assertThat(controlKeyPrefix).isEqualTo("KCTL");
        }

        @Test
        @DisplayName("With saved settings a new control is keyed with the saved prefix")
        void savedSettings_answersTheSavedPrefix() {
            // Arrange: the organization saved its own prefixes.
            anOrganizationWithSavedPrefixes();

            // Act: a control create asks for the prefix.
            String controlKeyPrefix = service.getControlKeyPrefix(organizationId);

            // Assert: the saved prefix comes back, as the settings screen shows it.
            assertThat(controlKeyPrefix).isEqualTo("ISMS");
        }
    }

    @Nested
    @DisplayName("Reading the risk key prefix")
    class GetRiskKeyPrefix {

        @Test
        @DisplayName("Without saved settings a new risk is keyed with KRSK")
        void noSavedSettings_answersKrsk() {
            // Arrange: the organization never saved its settings.
            anOrganizationWithoutSavedSettings();

            // Act: a risk create asks for the prefix.
            String riskKeyPrefix = service.getRiskKeyPrefix(organizationId);

            // Assert: the default prefix comes back.
            assertThat(riskKeyPrefix).isEqualTo("KRSK");
        }

        @Test
        @DisplayName("With saved settings a new risk is keyed with the saved prefix")
        void savedSettings_answersTheSavedPrefix() {
            // Arrange: the organization saved its own prefixes.
            anOrganizationWithSavedPrefixes();

            // Act: a risk create asks for the prefix.
            String riskKeyPrefix = service.getRiskKeyPrefix(organizationId);

            // Assert: the saved prefix comes back, as the settings screen shows it.
            assertThat(riskKeyPrefix).isEqualTo("RISK");
        }
    }

    @Nested
    @DisplayName("Reading the asset key prefix")
    class GetAssetKeyPrefix {

        @Test
        @DisplayName("Without saved settings a new asset is keyed with KAST")
        void noSavedSettings_answersKast() {
            // Arrange: the organization never saved its settings.
            anOrganizationWithoutSavedSettings();

            // Act: an asset create asks for the prefix.
            String assetKeyPrefix = service.getAssetKeyPrefix(organizationId);

            // Assert: the default prefix comes back.
            assertThat(assetKeyPrefix).isEqualTo("KAST");
        }

        @Test
        @DisplayName("With saved settings a new asset is keyed with the saved prefix")
        void savedSettings_answersTheSavedPrefix() {
            // Arrange: the organization saved its own prefixes.
            anOrganizationWithSavedPrefixes();

            // Act: an asset create asks for the prefix.
            String assetKeyPrefix = service.getAssetKeyPrefix(organizationId);

            // Assert: the saved prefix comes back, as the settings screen shows it.
            assertThat(assetKeyPrefix).isEqualTo("AST");
        }
    }

    @Nested
    @DisplayName("Reading the evidence key prefix")
    class GetEvidenceKeyPrefix {

        @Test
        @DisplayName("Without saved settings new evidence is keyed with KEVD")
        void noSavedSettings_answersKevd() {
            // Arrange: the organization never saved its settings.
            anOrganizationWithoutSavedSettings();

            // Act: an evidence create asks for the prefix.
            String evidenceKeyPrefix = service.getEvidenceKeyPrefix(organizationId);

            // Assert: the default prefix comes back.
            assertThat(evidenceKeyPrefix).isEqualTo("KEVD");
        }

        @Test
        @DisplayName("With saved settings new evidence is keyed with the saved prefix")
        void savedSettings_answersTheSavedPrefix() {
            // Arrange: the organization saved its own prefixes.
            anOrganizationWithSavedPrefixes();

            // Act: an evidence create asks for the prefix.
            String evidenceKeyPrefix = service.getEvidenceKeyPrefix(organizationId);

            // Assert: the saved prefix comes back, as the settings screen shows it.
            assertThat(evidenceKeyPrefix).isEqualTo("EVD");
        }
    }

    @Nested
    @DisplayName("Reading the playbook key prefix")
    class GetPlaybookKeyPrefix {

        @Test
        @DisplayName("Without saved settings a new playbook is keyed with KPBK")
        void noSavedSettings_answersKpbk() {
            // Arrange: the organization never saved its settings.
            anOrganizationWithoutSavedSettings();

            // Act: a playbook create asks for the prefix.
            String playbookKeyPrefix = service.getPlaybookKeyPrefix(organizationId);

            // Assert: the default prefix comes back.
            assertThat(playbookKeyPrefix).isEqualTo("KPBK");
        }

        @Test
        @DisplayName("A saved settings row keeps KPBK, which no screen changes")
        void savedSettings_answersKpbk() {
            // Arrange: the organization saved its other prefixes.
            anOrganizationWithSavedPrefixes();

            // Act: a playbook create asks for the prefix.
            String playbookKeyPrefix = service.getPlaybookKeyPrefix(organizationId);

            // Assert: the playbook prefix is still the default.
            assertThat(playbookKeyPrefix).isEqualTo("KPBK");
        }
    }

    @Nested
    @DisplayName("Reading the drill key prefix")
    class GetDrillKeyPrefix {

        @Test
        @DisplayName("Without saved settings a new drill is keyed with KDRL")
        void noSavedSettings_answersKdrl() {
            // Arrange: the organization never saved its settings.
            anOrganizationWithoutSavedSettings();

            // Act: a drill create asks for the prefix.
            String drillKeyPrefix = service.getDrillKeyPrefix(organizationId);

            // Assert: the default prefix comes back.
            assertThat(drillKeyPrefix).isEqualTo("KDRL");
        }

        @Test
        @DisplayName("A saved settings row keeps KDRL, which no screen changes")
        void savedSettings_answersKdrl() {
            // Arrange: the organization saved its other prefixes.
            anOrganizationWithSavedPrefixes();

            // Act: a drill create asks for the prefix.
            String drillKeyPrefix = service.getDrillKeyPrefix(organizationId);

            // Assert: the drill prefix is still the default.
            assertThat(drillKeyPrefix).isEqualTo("KDRL");
        }
    }
}

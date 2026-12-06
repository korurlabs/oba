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
 * Purpose:
 * Pins the settings writes: each register counter comes from its own atomic upsert, the control prefix is always
 * upserted, the risk, asset and evidence prefixes are written only when given, and the answer reads every prefix back,
 * with the default for a prefix never saved.
 *
 * Bigger picture:
 * Keys such as KRSK-7 are cited in audits, so numbers must never repeat under concurrent creates, and an update that
 * leaves a prefix out must not change the keys of items created later.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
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
     * Groups the tests of the four register counters.
     *
     * Bigger picture:
     * Each register numbers its items on its own, so a new risk never takes a number from the asset counter.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    class Counters {

        /**
         * Purpose:
         * Pins that the control, risk, asset and evidence numbers each come from their own counter upsert.
         *
         * Bigger picture:
         * The upsert increments in the database, so two creates at the same moment still get different numbers.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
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

    /**
     * Purpose:
     * Groups the tests of a settings update.
     *
     * Bigger picture:
     * The control prefix is required on every update, while the other three prefixes are optional so an older client
     * that only knows the control prefix keeps working.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    class UpdateComplianceSetting {

        /**
         * Purpose:
         * Lets the control prefix upsert answer the saved ISMS prefix in every test of the group.
         *
         * Bigger picture:
         * Every update writes the control prefix first, so the tests can focus on the optional prefixes.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @BeforeEach
        void controlPrefixSaves() {
            lenient().when(settingRepository.findControlKeyPrefixByOrganizationId(organizationId))
                    .thenReturn(Optional.empty());
            lenient().when(settingRepository.upsertControlKeyPrefix(organizationId, "ISMS", user.getId()))
                    .thenReturn("ISMS");
        }

        /**
         * Purpose:
         * Pins that an update with only the control prefix writes no other prefix and answers the defaults for the
         * rest.
         *
         * Bigger picture:
         * A null prefix means keep the saved one, so the keys of new risks, assets and evidence do not change by
         * accident.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void onlyTheControlPrefix_writesNoOtherPrefixAndAnswersTheDefaults() {
            ComplianceSettingResponse response = service.updateComplianceSetting(user, organizationId,
                    new ComplianceSettingUpdateRequest("ISMS", null, null, null));

            assertThat(response).isEqualTo(new ComplianceSettingResponse("ISMS", "KRSK", "KAST", "KEVD"));
            verify(settingRepository, never()).updateRiskKeyPrefix(any(), anyString());
            verify(settingRepository, never()).updateAssetKeyPrefix(any(), anyString());
            verify(settingRepository, never()).updateEvidenceKeyPrefix(any(), anyString());
        }

        /**
         * Purpose:
         * Pins that every given prefix is written after the control upsert and that the answer reads the new values
         * back.
         *
         * Bigger picture:
         * The control upsert creates the row, so the plain updates of the other prefixes must come after it to find a
         * row to change.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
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

        /**
         * Purpose:
         * Pins that one optional prefix is written alone and the two left out are not touched.
         *
         * Bigger picture:
         * An admin may rename only the asset keys, and the risk and evidence keys must stay as they were.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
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

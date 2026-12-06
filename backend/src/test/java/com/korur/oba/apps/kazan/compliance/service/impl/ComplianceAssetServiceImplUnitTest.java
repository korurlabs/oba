package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetUpdateRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetCategory;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetResourceType;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetStatus;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceAssetMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceAssetRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Pins the asset writes: a new asset gets its number and key before its first flush and starts ACTIVE, an update keeps
 * the status when none is given, every write checks the retirement reason, and a delete asks the validator first.
 *
 * Bigger picture:
 * Assets are what controls protect and risks threaten, so a refused write must not use up a number, and an asset that
 * risks still name must not disappear from the register.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
class ComplianceAssetServiceImplUnitTest {

    // The organization that owns the assets.
    private final UUID organizationId = UUID.randomUUID();

    // The asset that the update and delete tests change.
    private final UUID assetId = UUID.randomUUID();

    // The admin who writes the asset.
    private final User user = User.builder().id(UUID.randomUUID()).build();

    // Saves and deletes the assets.
    @Mock
    private ComplianceAssetRepository assetRepository;

    // Finds the asset and checks retirement and deletion.
    @Mock
    private ComplianceAssetValidator assetValidator;

    // Builds the answer after the write.
    @Mock
    private ComplianceAssetQueryService assetQueryService;

    // Issues the next asset number.
    @Mock
    private ComplianceSettingService settingService;

    // Reads the asset key prefix.
    @Mock
    private ComplianceSettingQueryService settingQueryService;

    // Records each write.
    @Mock
    private LoggingService loggingService;

    // The service under test, built with the real generated mapper.
    private ComplianceAssetServiceImpl service;

    /**
     * Purpose:
     * Builds the service with the real asset mapper and lets a save answer the asset it was given.
     *
     * Bigger picture:
     * The real mapper keeps the test honest about which request field lands on the asset.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @BeforeEach
    void setUp() {
        service = new ComplianceAssetServiceImpl(assetRepository, Mappers.getMapper(ComplianceAssetMapper.class),
                assetValidator, assetQueryService, settingService, settingQueryService, loggingService);
        lenient().when(assetRepository.saveAndFlush(any(ComplianceAsset.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    /**
     * Purpose:
     * Builds an infrastructure asset create request with a padded name and HIGH, MEDIUM and LOW ratings.
     *
     * Bigger picture:
     * Tests vary only the status and the retirement reason, the fields the retirement rule reads.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param status the requested status, or null to default it
     * @param retirementReason the retirement reason, or null
     * @return the asset create request
     */
    private static ComplianceAssetCreateRequest createRequest(ComplianceAssetStatus status, String retirementReason) {
        return new ComplianceAssetCreateRequest("  AKS production  ", ComplianceAssetCategory.INFRASTRUCTURE,
                "Lead Engineer", "Azure", ComplianceAssetLevel.HIGH, ComplianceAssetLevel.MEDIUM,
                ComplianceAssetLevel.LOW, null, status, retirementReason);
    }

    /**
     * Purpose:
     * Builds the same asset fields as {@link #createRequest} as an update request based on version 0.
     *
     * Bigger picture:
     * An update carries the version the client read; these unit tests do not check it, so it is always 0.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param status the requested status, or null to keep it
     * @param retirementReason the retirement reason, or null
     * @return the asset update request
     */
    private static ComplianceAssetUpdateRequest updateRequest(ComplianceAssetStatus status, String retirementReason) {
        return new ComplianceAssetUpdateRequest("  AKS production  ", ComplianceAssetCategory.INFRASTRUCTURE,
                "Lead Engineer", "Azure", ComplianceAssetLevel.HIGH, ComplianceAssetLevel.MEDIUM,
                ComplianceAssetLevel.LOW, null, status, retirementReason, 0L);
    }

    /**
     * Purpose:
     * Builds the stored asset number 3 with key AST-03 in the given status.
     *
     * Bigger picture:
     * Update and delete tests start from an existing asset whose key must survive the write.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param status the stored status
     * @return the stored asset
     */
    private ComplianceAsset stored(ComplianceAssetStatus status) {
        return ComplianceAsset.builder().id(assetId).organizationId(organizationId).number(3).key("AST-03")
                .name("old").status(status).build();
    }

    /**
     * Purpose:
     * Captures the one asset handed to the save.
     *
     * Bigger picture:
     * The service builds or changes the entity itself, so the test reads it back from the save.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the saved asset
     */
    private ComplianceAsset saved() {
        ArgumentCaptor<ComplianceAsset> captor = ArgumentCaptor.forClass(ComplianceAsset.class);
        verify(assetRepository).saveAndFlush(captor.capture());
        return captor.getValue();
    }

    /**
     * Purpose:
     * Groups the tests of an asset create.
     *
     * Bigger picture:
     * A create is the only write that issues a number, so the order of the check and the counter matters here.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    class CreateAsset {

        /**
         * Purpose:
         * Pins that a create without a status starts ACTIVE, takes number 7 and key AST-07, strips the name and records
         * the creator, with the retirement check before the counter and the flush.
         *
         * Bigger picture:
         * A newly registered asset is in use, and the key must be set before the first flush since the column is
         * required.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void noStatus_startsActiveWithItsKeyBeforeTheFlush() {
            when(settingService.nextAssetNumber(organizationId)).thenReturn(7);
            when(settingQueryService.getAssetKeyPrefix(organizationId)).thenReturn("AST");

            service.createAsset(user, organizationId, createRequest(null, null));

            ComplianceAsset asset = saved();
            assertThat(asset.getOrganizationId()).isEqualTo(organizationId);
            assertThat(asset.getNumber()).isEqualTo(7);
            assertThat(asset.getKey()).isEqualTo("AST-07");
            assertThat(asset.getStatus()).isEqualTo(ComplianceAssetStatus.ACTIVE);
            assertThat(asset.getName()).isEqualTo("AKS production");
            assertThat(asset.getCreatedById()).isEqualTo(user.getId());
            assertThat(asset.getUpdatedById()).isEqualTo(user.getId());
            InOrder order = inOrder(assetValidator, settingService, assetRepository, assetQueryService);
            order.verify(assetValidator).validateRetirement(ComplianceAssetStatus.ACTIVE, null);
            order.verify(settingService).nextAssetNumber(organizationId);
            order.verify(assetRepository).saveAndFlush(asset);
            order.verify(assetQueryService).toDetailResponse(organizationId, asset);
        }

        /**
         * Purpose:
         * Pins that the key keeps ASCII digits, AST-12, while the JVM default locale is Arabic.
         *
         * Bigger picture:
         * An Arabic locale formats digits as Eastern Arabic numerals, and a key in those digits would not match a
         * search or an import.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void arabicDefaultLocale_keyDigitsStayAscii() {
            Locale before = Locale.getDefault();
            Locale.setDefault(Locale.forLanguageTag("ar-EG"));
            try {
                when(settingService.nextAssetNumber(organizationId)).thenReturn(12);
                when(settingQueryService.getAssetKeyPrefix(organizationId)).thenReturn("AST");

                service.createAsset(user, organizationId, createRequest(null, null));

                assertThat(saved().getKey()).isEqualTo("AST-12");
            } finally {
                Locale.setDefault(before);
            }
        }

        /**
         * Purpose:
         * Pins that a retired asset without a reason is refused before a number is issued or anything is saved.
         *
         * Bigger picture:
         * The reason explains why an asset left scope, and a gap in the numbers would look like a deleted asset.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void retiredWithoutReason_isRefusedBeforeANumberIsIssued() {
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_RETIREMENT_INCONSISTENT,
                    Map.of())).when(assetValidator).validateRetirement(ComplianceAssetStatus.RETIRED, null);

            assertThatThrownBy(() -> service.createAsset(user, organizationId,
                    createRequest(ComplianceAssetStatus.RETIRED, null))).isInstanceOf(ValidationException.class);

            verify(settingService, never()).nextAssetNumber(organizationId);
            verify(assetRepository, never()).saveAndFlush(any());
        }
    }

    /**
     * Purpose:
     * Groups the tests of an asset update.
     *
     * Bigger picture:
     * An update changes the description and status of an asset but never its key.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    class UpdateAsset {

        /**
         * Purpose:
         * Pins that an update without a status keeps RETIRED, takes the new reason, keeps key AST-03 and records the
         * editor, with the retirement check on the kept status.
         *
         * Bigger picture:
         * A client that edits only the description must not bring a retired asset back into scope.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void noStatus_keepsTheCurrentStatusAndRecordsTheEditor() {
            ComplianceAsset asset = stored(ComplianceAssetStatus.RETIRED);
            asset.setRetirementReason("Replaced");
            when(assetValidator.ensureAssetExists(organizationId, assetId)).thenReturn(asset);

            service.updateAsset(user, organizationId, assetId, updateRequest(null, "Replaced by AKS"));

            ComplianceAsset updated = saved();
            assertThat(updated.getStatus()).isEqualTo(ComplianceAssetStatus.RETIRED);
            assertThat(updated.getRetirementReason()).isEqualTo("Replaced by AKS");
            assertThat(updated.getKey()).isEqualTo("AST-03");
            assertThat(updated.getUpdatedById()).isEqualTo(user.getId());
            verify(assetValidator).ensureVersion(organizationId, asset, 0L);
            verify(assetValidator).validateRetirement(ComplianceAssetStatus.RETIRED, "Replaced by AKS");
        }

        /**
         * Purpose:
         * Pins that a given status replaces the stored one and is checked with its reason.
         *
         * Bigger picture:
         * Retiring an asset is an edit like any other, and the reason rule must apply to it.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void givenStatus_replacesTheCurrentStatus() {
            when(assetValidator.ensureAssetExists(organizationId, assetId))
                    .thenReturn(stored(ComplianceAssetStatus.ACTIVE));

            service.updateAsset(user, organizationId, assetId, updateRequest(ComplianceAssetStatus.RETIRED, "Gone"));

            assertThat(saved().getStatus()).isEqualTo(ComplianceAssetStatus.RETIRED);
            verify(assetValidator).validateRetirement(ComplianceAssetStatus.RETIRED, "Gone");
        }

        /**
         * Purpose:
         * Pins that a stale version is refused before any field changes or anything is saved.
         *
         * Bigger picture:
         * Someone saved the asset after this client read it, so the edit must not overwrite that change.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void staleVersion_throwsConflictAndChangesNothing() {
            ComplianceAsset asset = stored(ComplianceAssetStatus.ACTIVE);
            asset.setVersion(2L);
            String oldName = asset.getName();
            when(assetValidator.ensureAssetExists(organizationId, assetId)).thenReturn(asset);
            doThrow(new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_ASSET_VERSION_OUTDATED, Map.of()))
                    .when(assetValidator).ensureVersion(organizationId, asset, 0L);

            assertThatThrownBy(() -> service.updateAsset(user, organizationId, assetId,
                    updateRequest(ComplianceAssetStatus.RETIRED, "Gone"))).isInstanceOf(ConflictException.class);

            assertThat(asset.getName()).isEqualTo(oldName);
            assertThat(asset.getStatus()).isEqualTo(ComplianceAssetStatus.ACTIVE);
            verify(assetRepository, never()).saveAndFlush(any());
        }
    }

    /**
     * Purpose:
     * Groups the tests of the text normalisation of an asset create and update.
     *
     * Bigger picture:
     * The mapper copies texts as sent, so the service strips them and stores a blank optional text as null before any
     * check reads them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Nested
    class NormalizeTexts {

        /**
         * Purpose:
         * Pins that a create strips the name and the owner role, stores the blank location, description and retirement
         * reason as null and the padded ones stripped, before the retirement check reads the reason.
         *
         * Bigger picture:
         * A padded name would show in the register and break a search, and an optional text has one empty state, so the
         * retirement check sees no reason instead of spaces.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        void create_paddedTextsAndBlankOptionals_stripsAndClearsBeforeTheChecks() {
            when(settingQueryService.getAssetKeyPrefix(organizationId)).thenReturn("AST");

            service.createAsset(user, organizationId, new ComplianceAssetCreateRequest("  AKS production  ",
                    ComplianceAssetCategory.INFRASTRUCTURE, "  Lead Engineer  ", "   ", ComplianceAssetLevel.HIGH,
                    ComplianceAssetLevel.MEDIUM, ComplianceAssetLevel.LOW, "  Runs Oba  ", null, " "));

            ComplianceAsset asset = saved();
            assertThat(asset.getName()).isEqualTo("AKS production");
            assertThat(asset.getOwnerRole()).isEqualTo("Lead Engineer");
            assertThat(asset.getLocation()).isNull();
            assertThat(asset.getDescription()).isEqualTo("Runs Oba");
            assertThat(asset.getRetirementReason()).isNull();
            verify(assetValidator).validateRetirement(ComplianceAssetStatus.ACTIVE, null);
        }

        /**
         * Purpose:
         * Pins that an update strips the texts and stores a blank optional text as null, also the retirement reason the
         * retirement check reads.
         *
         * Bigger picture:
         * An edit is a full replace, so the same rules as a create apply, and a reason of spaces must not pass for a
         * reason.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        void update_paddedTextsAndBlankOptionals_stripsAndClearsBeforeTheChecks() {
            when(assetValidator.ensureAssetExists(organizationId, assetId))
                    .thenReturn(stored(ComplianceAssetStatus.ACTIVE));

            service.updateAsset(user, organizationId, assetId, new ComplianceAssetUpdateRequest(" AKS ",
                    ComplianceAssetCategory.INFRASTRUCTURE, " CTO ", "  West Europe  ", ComplianceAssetLevel.HIGH,
                    ComplianceAssetLevel.MEDIUM, ComplianceAssetLevel.LOW, "  ", ComplianceAssetStatus.RETIRED,
                    "  Replaced  ", 0L));

            ComplianceAsset updated = saved();
            assertThat(updated.getName()).isEqualTo("AKS");
            assertThat(updated.getOwnerRole()).isEqualTo("CTO");
            assertThat(updated.getLocation()).isEqualTo("West Europe");
            assertThat(updated.getDescription()).isNull();
            assertThat(updated.getRetirementReason()).isEqualTo("Replaced");
            verify(assetValidator).validateRetirement(ComplianceAssetStatus.RETIRED, "Replaced");
        }
    }

    /**
     * Purpose:
     * Groups the tests of an asset delete.
     *
     * Bigger picture:
     * Assets are hard deleted, so the validator decides first whether anything still depends on the asset.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    class DeleteAsset {

        /**
         * Purpose:
         * Pins that a deletable asset is checked, deleted and flushed in that order.
         *
         * Bigger picture:
         * The flush makes a foreign key failure surface inside the request instead of at commit.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void deletableAsset_isDeletedAndFlushed() {
            ComplianceAsset asset = stored(ComplianceAssetStatus.ACTIVE);
            when(assetValidator.ensureAssetExists(organizationId, assetId)).thenReturn(asset);

            service.deleteAsset(user, organizationId, assetId);

            InOrder order = inOrder(assetValidator, assetRepository);
            order.verify(assetValidator).ensureDeletable(asset);
            order.verify(assetRepository).delete(asset);
            order.verify(assetRepository).flush();
        }

        /**
         * Purpose:
         * Pins that an asset that risks link to is refused with a conflict and not deleted.
         *
         * Bigger picture:
         * Removing it would leave those risks without the asset their scenario is about.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void assetRisksLinkTo_isNotDeleted() {
            ComplianceAsset asset = stored(ComplianceAssetStatus.ACTIVE);
            when(assetValidator.ensureAssetExists(organizationId, assetId)).thenReturn(asset);
            doThrow(new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_ASSET_HAS_RISKS, Map.of()))
                    .when(assetValidator).ensureDeletable(asset);

            assertThatThrownBy(() -> service.deleteAsset(user, organizationId, assetId))
                    .isInstanceOf(ConflictException.class);

            verify(assetRepository, never()).delete(any(ComplianceAsset.class));
        }

        @Test
        void assetWithLinkedParts_setsThePartsBackToNewBeforeTheDelete() {
            ComplianceAsset asset = stored(ComplianceAssetStatus.ACTIVE);
            ComplianceAsset part = ComplianceAsset.builder().id(UUID.randomUUID()).organizationId(organizationId)
                    .source(ComplianceAssetSource.GITHUB).resourceType(ComplianceAssetResourceType.GITHUB_REPOSITORY)
                    .discoveryStatus(ComplianceAssetDiscoveryStatus.LINKED).partOfId(asset.getId()).reviewNote("docs")
                    .reviewedById(user.getId()).build();
            when(assetValidator.ensureAssetExists(organizationId, assetId)).thenReturn(asset);
            when(assetRepository.findByOrganizationIdAndPartOfId(organizationId, assetId)).thenReturn(List.of(part));

            service.deleteAsset(user, organizationId, assetId);

            assertThat(part.getDiscoveryStatus()).isEqualTo(ComplianceAssetDiscoveryStatus.NEW);
            assertThat(part.getPartOfId()).isNull();
            assertThat(part.getReviewNote()).isNull();
            assertThat(part.getReviewedById()).isNull();
            InOrder order = inOrder(assetValidator, assetRepository);
            order.verify(assetValidator).ensureDeletable(asset);
            order.verify(assetRepository).saveAllAndFlush(List.of(part));
            order.verify(assetRepository).delete(asset);
        }

        @Test
        void assetWithoutParts_savesNoParts() {
            ComplianceAsset asset = stored(ComplianceAssetStatus.ACTIVE);
            when(assetValidator.ensureAssetExists(organizationId, assetId)).thenReturn(asset);
            when(assetRepository.findByOrganizationIdAndPartOfId(organizationId, assetId)).thenReturn(List.of());

            service.deleteAsset(user, organizationId, assetId);

            verify(assetRepository, never()).saveAllAndFlush(any());
            verify(assetRepository).delete(asset);
        }
    }
}

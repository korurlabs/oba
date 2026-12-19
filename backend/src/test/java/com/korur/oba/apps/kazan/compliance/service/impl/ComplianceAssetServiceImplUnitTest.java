package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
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
import com.korur.oba.apps.kazan.backup.service.BackupSourceQueryService;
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
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.keysequence.enums.KeySequenceKind;
import com.korur.oba.shrine.keysequence.service.KeySequenceQueryService;
import com.korur.oba.shrine.keysequence.service.KeySequenceService;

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
 * @updated 2026-12-16
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Compliance asset writes")
class ComplianceAssetServiceImplUnitTest {

    // The member every request names as the owner of the asset.
    private static final UUID OWNER_ID = UUID.randomUUID();

    // The Otak supplier every request names as the provider of the asset.
    private static final UUID SUPPLIER_ID = UUID.randomUUID();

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
    private KeySequenceService settingService;

    // Reads the asset key prefix.
    @Mock
    private KeySequenceQueryService settingQueryService;

    // Records each write.
    @Mock
    private LoggingService loggingService;

    // Names the backup sources that follow an asset, none unless a test says so.
    @Mock
    private BackupSourceQueryService backupSourceQueryService;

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
                assetValidator, assetQueryService, settingService, settingQueryService, loggingService,
                backupSourceQueryService);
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
     * @updated 2026-12-16
     * @param status the requested status, or null to default it
     * @param retirementReason the retirement reason, or null
     * @return the asset create request
     */
    private static ComplianceAssetCreateRequest anInfrastructureAssetCreateRequest(ComplianceAssetStatus status,
            String retirementReason) {
        return new ComplianceAssetCreateRequest("  AKS production  ", ComplianceAssetCategory.INFRASTRUCTURE,
                OWNER_ID, SUPPLIER_ID, "Azure", ComplianceAssetLevel.HIGH, ComplianceAssetLevel.MEDIUM,
                ComplianceAssetLevel.LOW, null, status, retirementReason);
    }

    /**
     * Purpose:
     * Builds the same asset fields as {@link #anInfrastructureAssetCreateRequest} as an update request based on
     * version 0.
     *
     * Bigger picture:
     * An update carries the version the client read; most tests leave the version check to the validator, so it is
     * always 0.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-16
     * @param status the requested status, or null to keep it
     * @param retirementReason the retirement reason, or null
     * @return the asset update request
     */
    private static ComplianceAssetUpdateRequest anInfrastructureAssetUpdateRequest(ComplianceAssetStatus status,
            String retirementReason) {
        return new ComplianceAssetUpdateRequest("  AKS production  ", ComplianceAssetCategory.INFRASTRUCTURE,
                OWNER_ID, SUPPLIER_ID, "Azure", ComplianceAssetLevel.HIGH, ComplianceAssetLevel.MEDIUM,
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
     * @updated 2026-12-07
     * @param status the stored status
     * @return the stored asset
     */
    private ComplianceAsset aStoredAsset(ComplianceAssetStatus status) {
        return ComplianceAsset.builder().id(assetId).organizationId(organizationId).number(3).key("AST-03")
                .name("old").status(status).build();
    }

    /**
     * Purpose:
     * Makes the organization hold the given stored asset under the asset ID of the tests.
     *
     * Bigger picture:
     * Update and delete load the asset through the validator before they change it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param asset the stored asset
     */
    private void theOrganizationHolds(ComplianceAsset asset) {
        when(assetValidator.ensureAssetExists(organizationId, assetId)).thenReturn(asset);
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
     * @updated 2026-12-07
     * @return the saved asset
     */
    private ComplianceAsset theSavedAsset() {
        ArgumentCaptor<ComplianceAsset> captor = ArgumentCaptor.forClass(ComplianceAsset.class);
        verify(assetRepository).saveAndFlush(captor.capture());
        return captor.getValue();
    }

    @Nested
    @DisplayName("Registering a new asset")
    class CreateAsset {

        @Test
        @DisplayName("A new asset without a status starts ACTIVE and gets its number and key before its first flush")
        void noStatus_startsActiveWithItsKeyBeforeTheFlush() {
            // Arrange
            // The asset counter issues number 7 and the organization keys assets with AST.
            when(settingService.nextNumber(organizationId, KeySequenceKind.ASSET)).thenReturn(7);
            when(settingQueryService.getPrefix(organizationId, KeySequenceKind.ASSET)).thenReturn("AST");

            // Act: the admin registers an asset without a status.
            service.createAsset(user, organizationId, anInfrastructureAssetCreateRequest(null, null));

            // Assert: the saved asset is ACTIVE as AST-07 with a stripped name and the admin as creator and editor.
            ComplianceAsset createdAsset = theSavedAsset();
            assertThat(createdAsset.getOrganizationId()).isEqualTo(organizationId);
            assertThat(createdAsset.getNumber()).isEqualTo(7);
            assertThat(createdAsset.getKey()).isEqualTo("AST-07");
            assertThat(createdAsset.getStatus()).isEqualTo(ComplianceAssetStatus.ACTIVE);
            assertThat(createdAsset.getName()).isEqualTo("AKS production");
            assertThat(createdAsset.getCreatedById()).isEqualTo(user.getId());
            assertThat(createdAsset.getUpdatedById()).isEqualTo(user.getId());
            // Assert: the retirement check ran before the counter, and the answer was built after the flush.
            InOrder writeOrder = inOrder(assetValidator, settingService, assetRepository, assetQueryService);
            writeOrder.verify(assetValidator).validateRetirement(ComplianceAssetStatus.ACTIVE, null);
            writeOrder.verify(settingService).nextNumber(organizationId, KeySequenceKind.ASSET);
            writeOrder.verify(assetRepository).saveAndFlush(createdAsset);
            writeOrder.verify(assetQueryService).toDetailResponse(organizationId, createdAsset);
        }

        @Test
        @DisplayName("The asset key keeps ASCII digits even when the server runs in an Arabic locale")
        void arabicDefaultLocale_keyDigitsStayAscii() {
            // Arrange
            // The server default locale is Arabic, the counter issues 12 and the prefix is AST.
            Locale localeBefore = Locale.getDefault();
            Locale.setDefault(Locale.forLanguageTag("ar-EG"));
            try {
                when(settingService.nextNumber(organizationId, KeySequenceKind.ASSET)).thenReturn(12);
                when(settingQueryService.getPrefix(organizationId, KeySequenceKind.ASSET)).thenReturn("AST");

                // Act: the admin registers an asset.
                service.createAsset(user, organizationId, anInfrastructureAssetCreateRequest(null, null));

                // Assert: the key is AST-12 in ASCII digits.
                assertThat(theSavedAsset().getKey()).isEqualTo("AST-12");
            } finally {
                Locale.setDefault(localeBefore);
            }
        }

        @Test
        @DisplayName("A retired asset without a reason is refused before a number is used up")
        void retiredWithoutReason_isRefusedBeforeANumberIsIssued() {
            // Arrange: the retirement check refuses RETIRED without a reason.
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_RETIREMENT_INCONSISTENT,
                    Map.of())).when(assetValidator).validateRetirement(ComplianceAssetStatus.RETIRED, null);

            // Act: the admin registers a retired asset without a reason.
            // Assert: the create is refused, no number was issued and nothing was saved.
            assertThatThrownBy(() -> service.createAsset(user, organizationId,
                    anInfrastructureAssetCreateRequest(ComplianceAssetStatus.RETIRED, null)))
                    .isInstanceOf(ValidationException.class);
            verify(settingService, never()).nextNumber(organizationId, KeySequenceKind.ASSET);
            verify(assetRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("Padded texts are stripped and blank optional texts are stored empty before the retirement check")
        void paddedTextsAndBlankOptionals_stripsAndClearsBeforeTheChecks() {
            // Arrange: the organization keys assets with AST.
            when(settingQueryService.getPrefix(organizationId, KeySequenceKind.ASSET)).thenReturn("AST");

            // Act: the admin registers an asset with padded texts and blank optional texts.
            service.createAsset(user, organizationId, new ComplianceAssetCreateRequest("  AKS production  ",
                    ComplianceAssetCategory.INFRASTRUCTURE, OWNER_ID, null, "   ", ComplianceAssetLevel.HIGH,
                    ComplianceAssetLevel.MEDIUM, ComplianceAssetLevel.LOW, "  Runs Oba  ", null, " "));

            // Assert: the texts are stripped, the blanks are null, and the check saw no reason.
            ComplianceAsset createdAsset = theSavedAsset();
            assertThat(createdAsset.getName()).isEqualTo("AKS production");
            assertThat(createdAsset.getLocation()).isNull();
            assertThat(createdAsset.getDescription()).isEqualTo("Runs Oba");
            assertThat(createdAsset.getRetirementReason()).isNull();
            verify(assetValidator).validateRetirement(ComplianceAssetStatus.ACTIVE, null);
        }

        /**
         * Purpose:
         * Checks that a create checks the owner's membership and stores the owner.
         *
         * Bigger picture:
         * The owner answers for the asset's protection, so only an active member is stored.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("The owner the request names is checked to be a member and stored on the new asset")
        void ownerGiven_isCheckedAndStored() {
            // Arrange: the organization keys assets with AST.
            when(settingQueryService.getPrefix(organizationId, KeySequenceKind.ASSET)).thenReturn("AST");

            // Act: the admin registers an asset with an owner.
            service.createAsset(user, organizationId, anInfrastructureAssetCreateRequest(null, null));

            // Assert: the owner was checked in the organization and stored on the asset.
            verify(assetValidator).ensureOwnerIsMember(organizationId, OWNER_ID);
            assertThat(theSavedAsset().getOwnerId()).isEqualTo(OWNER_ID);
        }

        /**
         * Purpose:
         * Checks that a create naming an owner who is no member is refused before a number is taken.
         *
         * Bigger picture:
         * A refused create must not use up a number of the asset key counter.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("An owner who is no active member is refused before a number is used up")
        void ownerNotMember_isRefusedBeforeANumberIsIssued() {
            // Arrange: the owner check refuses the owner the request names.
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_OWNER_NOT_MEMBER,
                    Map.of())).when(assetValidator).ensureOwnerIsMember(organizationId, OWNER_ID);

            // Act: the admin registers an asset with that owner.
            // Assert: the create is refused, no number was issued and nothing was saved.
            assertThatThrownBy(() -> service.createAsset(user, organizationId,
                    anInfrastructureAssetCreateRequest(null, null)))
                    .isInstanceOf(ValidationException.class);
            verify(settingService, never()).nextNumber(organizationId, KeySequenceKind.ASSET);
            verify(assetRepository, never()).saveAndFlush(any());
        }

        /**
         * Purpose:
         * Checks that the supplier a create names is checked in Otak and stored on the new asset.
         *
         * Bigger picture:
         * The asset names the Otak supplier that provides it, and only a supplier of the organization.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("The supplier the request names is checked to be a supplier and stored on the new asset")
        void supplierGiven_isCheckedAndStored() {
            // Arrange: the organization keys assets with AST.
            when(settingQueryService.getPrefix(organizationId, KeySequenceKind.ASSET)).thenReturn("AST");

            // Act: the admin registers an asset with a supplier.
            service.createAsset(user, organizationId, anInfrastructureAssetCreateRequest(null, null));

            // Assert: the supplier was checked in the organization and stored on the asset.
            verify(assetValidator).ensureSupplierIsSupplier(organizationId, SUPPLIER_ID);
            assertThat(theSavedAsset().getSupplierId()).isEqualTo(SUPPLIER_ID);
        }

        /**
         * Purpose:
         * Checks that a create naming a relation that is no supplier is refused before a number is taken.
         *
         * Bigger picture:
         * A refused create must not use up a number of the asset key counter.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("A supplier that is no supplier relation of the organization is refused before a number is used up")
        void supplierNotSupplier_isRefusedBeforeANumberIsIssued() {
            // Arrange: the supplier check refuses the supplier the request names.
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_SUPPLIER_NOT_SUPPLIER,
                    Map.of())).when(assetValidator).ensureSupplierIsSupplier(organizationId, SUPPLIER_ID);

            // Act: the admin registers an asset with that supplier.
            // Assert: the create is refused, no number was issued and nothing was saved.
            assertThatThrownBy(() -> service.createAsset(user, organizationId,
                    anInfrastructureAssetCreateRequest(null, null)))
                    .isInstanceOf(ValidationException.class);
            verify(settingService, never()).nextNumber(organizationId, KeySequenceKind.ASSET);
            verify(assetRepository, never()).saveAndFlush(any());
        }
    }

    @Nested
    @DisplayName("Editing an asset")
    class UpdateAsset {

        @Test
        @DisplayName("An edit without a status keeps the asset retired, keeps its key and records the editor")
        void noStatus_keepsTheCurrentStatusAndRecordsTheEditor() {
            // Arrange
            // The organization holds a retired asset with a reason.
            ComplianceAsset retiredAsset = aStoredAsset(ComplianceAssetStatus.RETIRED);
            retiredAsset.setRetirementReason("Replaced");
            theOrganizationHolds(retiredAsset);

            // Act: the admin edits the reason without sending a status.
            service.updateAsset(user, organizationId, assetId,
                    anInfrastructureAssetUpdateRequest(null, "Replaced by AKS"));

            // Assert: the asset stays RETIRED as AST-03 with the new reason, checked on the kept status.
            ComplianceAsset updatedAsset = theSavedAsset();
            assertThat(updatedAsset.getStatus()).isEqualTo(ComplianceAssetStatus.RETIRED);
            assertThat(updatedAsset.getRetirementReason()).isEqualTo("Replaced by AKS");
            assertThat(updatedAsset.getKey()).isEqualTo("AST-03");
            assertThat(updatedAsset.getUpdatedById()).isEqualTo(user.getId());
            verify(assetValidator).ensureVersion(organizationId, retiredAsset, 0L);
            verify(assetValidator).validateRetirement(ComplianceAssetStatus.RETIRED, "Replaced by AKS");
        }

        @Test
        @DisplayName("A given status replaces the stored one and is checked with its reason")
        void givenStatus_replacesTheCurrentStatus() {
            // Arrange: the organization holds an active asset.
            theOrganizationHolds(aStoredAsset(ComplianceAssetStatus.ACTIVE));

            // Act: the admin retires the asset with a reason.
            service.updateAsset(user, organizationId, assetId,
                    anInfrastructureAssetUpdateRequest(ComplianceAssetStatus.RETIRED, "Gone"));

            // Assert: the saved asset is RETIRED, and the reason was checked.
            assertThat(theSavedAsset().getStatus()).isEqualTo(ComplianceAssetStatus.RETIRED);
            verify(assetValidator).validateRetirement(ComplianceAssetStatus.RETIRED, "Gone");
        }

        @Test
        @DisplayName("An edit of an outdated version is refused and does not overwrite the newer save")
        void staleVersion_throwsConflictAndChangesNothing() {
            // Arrange
            // The organization holds an active asset at version 2, while the client read version 0.
            ComplianceAsset activeAsset = aStoredAsset(ComplianceAssetStatus.ACTIVE);
            activeAsset.setVersion(2L);
            String nameBefore = activeAsset.getName();
            theOrganizationHolds(activeAsset);
            doThrow(new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_ASSET_VERSION_OUTDATED, Map.of()))
                    .when(assetValidator).ensureVersion(organizationId, activeAsset, 0L);

            // Act: the admin saves an edit based on version 0.
            // Assert: the edit is refused, no field changed and nothing was saved.
            assertThatThrownBy(() -> service.updateAsset(user, organizationId, assetId,
                    anInfrastructureAssetUpdateRequest(ComplianceAssetStatus.RETIRED, "Gone")))
                    .isInstanceOf(ConflictException.class);
            assertThat(activeAsset.getName()).isEqualTo(nameBefore);
            assertThat(activeAsset.getStatus()).isEqualTo(ComplianceAssetStatus.ACTIVE);
            verify(assetRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("Padded texts are stripped and a reason of spaces does not pass for a retirement reason")
        void paddedTextsAndBlankOptionals_stripsAndClearsBeforeTheChecks() {
            // Arrange: the organization holds an active asset.
            theOrganizationHolds(aStoredAsset(ComplianceAssetStatus.ACTIVE));

            // Act: the admin retires the asset with padded texts and a blank description.
            service.updateAsset(user, organizationId, assetId, new ComplianceAssetUpdateRequest(" AKS ",
                    ComplianceAssetCategory.INFRASTRUCTURE, OWNER_ID, null, "  West Europe  ", ComplianceAssetLevel.HIGH,
                    ComplianceAssetLevel.MEDIUM, ComplianceAssetLevel.LOW, "  ", ComplianceAssetStatus.RETIRED,
                    "  Replaced  ", 0L));

            // Assert: the texts are stripped, the blank description is null, and the check saw the stripped reason.
            ComplianceAsset updatedAsset = theSavedAsset();
            assertThat(updatedAsset.getName()).isEqualTo("AKS");
            assertThat(updatedAsset.getLocation()).isEqualTo("West Europe");
            assertThat(updatedAsset.getDescription()).isNull();
            assertThat(updatedAsset.getRetirementReason()).isEqualTo("Replaced");
            verify(assetValidator).validateRetirement(ComplianceAssetStatus.RETIRED, "Replaced");
        }

        /**
         * Purpose:
         * Checks that an edit checks the owner's membership and stores the owner.
         *
         * Bigger picture:
         * An asset whose owner left is saved again only with an owner who is an active member.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("The owner the edit names is checked to be a member and stored on the asset")
        void ownerGiven_isCheckedAndStored() {
            // Arrange: the organization holds an active asset.
            theOrganizationHolds(aStoredAsset(ComplianceAssetStatus.ACTIVE));

            // Act: the admin edits the asset with an owner.
            service.updateAsset(user, organizationId, assetId, anInfrastructureAssetUpdateRequest(null, null));

            // Assert: the owner was checked in the organization and stored on the asset.
            verify(assetValidator).ensureOwnerIsMember(organizationId, OWNER_ID);
            assertThat(theSavedAsset().getOwnerId()).isEqualTo(OWNER_ID);
        }

        /**
         * Purpose:
         * Checks that an edit naming an owner who is no member is refused and saves nothing.
         *
         * Bigger picture:
         * A refused edit leaves the stored asset as it was.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("An edit naming an owner who is no active member is refused and saves nothing")
        void ownerNotMember_isRefusedAndSavesNothing() {
            // Arrange
            // The organization holds an active asset, and the owner check refuses the owner the edit names.
            theOrganizationHolds(aStoredAsset(ComplianceAssetStatus.ACTIVE));
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_OWNER_NOT_MEMBER,
                    Map.of())).when(assetValidator).ensureOwnerIsMember(organizationId, OWNER_ID);

            // Act: the admin saves the edit.
            // Assert: the edit is refused and nothing was saved.
            assertThatThrownBy(() -> service.updateAsset(user, organizationId, assetId,
                    anInfrastructureAssetUpdateRequest(null, null)))
                    .isInstanceOf(ValidationException.class);
            verify(assetRepository, never()).saveAndFlush(any());
        }

        /**
         * Purpose:
         * Checks that an edit without a supplier clears the stored one.
         *
         * Bigger picture:
         * An edit replaces every field the client owns, so an absent supplier means the asset has none.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("An edit without a supplier clears the stored supplier")
        void noSupplier_clearsTheStoredSupplier() {
            // Arrange: the organization holds an active asset that names a supplier.
            ComplianceAsset storedAsset = aStoredAsset(ComplianceAssetStatus.ACTIVE);
            storedAsset.setSupplierId(SUPPLIER_ID);
            theOrganizationHolds(storedAsset);

            // Act: the admin saves the edit without a supplier.
            service.updateAsset(user, organizationId, assetId, new ComplianceAssetUpdateRequest("AKS",
                    ComplianceAssetCategory.INFRASTRUCTURE, OWNER_ID, null, null, ComplianceAssetLevel.HIGH,
                    ComplianceAssetLevel.MEDIUM, ComplianceAssetLevel.LOW, null, null, null, 0L));

            // Assert: the check saw no supplier and the asset was saved without one.
            verify(assetValidator).ensureSupplierIsSupplier(organizationId, null);
            assertThat(theSavedAsset().getSupplierId()).isNull();
        }

        /**
         * Purpose:
         * Checks that an edit naming a relation that is no supplier is refused and saves nothing.
         *
         * Bigger picture:
         * A relation can stop being a supplier after it was linked, so every edit checks it and a refused edit leaves the stored asset as it was.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("An edit naming a relation that is no supplier is refused and saves nothing")
        void supplierNotSupplier_isRefusedAndSavesNothing() {
            // Arrange
            // The organization holds an active asset, and the supplier check refuses the supplier the edit names.
            theOrganizationHolds(aStoredAsset(ComplianceAssetStatus.ACTIVE));
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_SUPPLIER_NOT_SUPPLIER,
                    Map.of())).when(assetValidator).ensureSupplierIsSupplier(organizationId, SUPPLIER_ID);

            // Act: the admin saves the edit.
            // Assert: the edit is refused and nothing was saved.
            assertThatThrownBy(() -> service.updateAsset(user, organizationId, assetId,
                    anInfrastructureAssetUpdateRequest(null, null)))
                    .isInstanceOf(ValidationException.class);
            verify(assetRepository, never()).saveAndFlush(any());
        }
    }

    @Nested
    @DisplayName("Deleting an asset")
    class DeleteAsset {

        @Test
        @DisplayName("An asset nothing depends on is checked, deleted and flushed so a database refusal shows at once")
        void deletableAsset_isDeletedAndFlushed() {
            // Arrange: the organization holds an active asset.
            ComplianceAsset activeAsset = aStoredAsset(ComplianceAssetStatus.ACTIVE);
            theOrganizationHolds(activeAsset);

            // Act: the admin deletes the asset.
            service.deleteAsset(user, organizationId, assetId);

            // Assert: the delete check ran first, then the delete and the flush.
            InOrder deleteOrder = inOrder(assetValidator, assetRepository);
            deleteOrder.verify(assetValidator).ensureDeletable(activeAsset);
            deleteOrder.verify(assetRepository).delete(activeAsset);
            deleteOrder.verify(assetRepository).flush();
        }

        @Test
        @DisplayName("The names of the backup sources are read first and the live-source rule runs before the other delete rules")
        void backupSourcesAreChecked_beforeTheOtherDeleteRules() {
            // Arrange: the organization holds an active asset that a source named Prod DB follows.
            ComplianceAsset followedAsset = aStoredAsset(ComplianceAssetStatus.ACTIVE);
            theOrganizationHolds(followedAsset);
            when(backupSourceQueryService.listSourceNamesByAssetId(organizationId, assetId))
                    .thenReturn(List.of("Prod DB"));

            // Act: the admin deletes the asset.
            service.deleteAsset(user, organizationId, assetId);

            // Assert: the names went to the live-source rule, which ran before ensureDeletable.
            InOrder checkOrder = inOrder(backupSourceQueryService, assetValidator);
            checkOrder.verify(backupSourceQueryService).listSourceNamesByAssetId(organizationId, assetId);
            checkOrder.verify(assetValidator).ensureNoLiveBackupSource(followedAsset, List.of("Prod DB"));
            checkOrder.verify(assetValidator).ensureDeletable(followedAsset);
        }

        @Test
        @DisplayName("An asset a live backup source follows is refused with KAZ_STA_038 and stays in the register")
        void assetFollowedByBackupSource_isNotDeleted() {
            // Arrange
            ComplianceAsset followedAsset = aStoredAsset(ComplianceAssetStatus.ACTIVE);
            theOrganizationHolds(followedAsset);
            when(backupSourceQueryService.listSourceNamesByAssetId(organizationId, assetId))
                    .thenReturn(List.of("Prod DB"));
            doThrow(new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_ASSET_HAS_BACKUP_SOURCES, Map.of()))
                    .when(assetValidator).ensureNoLiveBackupSource(followedAsset, List.of("Prod DB"));

            // Act and Assert: the delete is refused before the other rules run, and nothing was deleted.
            assertThatThrownBy(() -> service.deleteAsset(user, organizationId, assetId))
                    .isInstanceOf(ConflictException.class);
            verify(assetValidator, never()).ensureDeletable(any(ComplianceAsset.class));
            verify(assetRepository, never()).delete(any(ComplianceAsset.class));
        }

        @Test
        @DisplayName("An asset that risks still name is refused and stays in the register")
        void assetRisksLinkTo_isNotDeleted() {
            // Arrange
            // The organization holds an asset that risks link to.
            ComplianceAsset linkedAsset = aStoredAsset(ComplianceAssetStatus.ACTIVE);
            theOrganizationHolds(linkedAsset);
            doThrow(new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_ASSET_HAS_RISKS, Map.of()))
                    .when(assetValidator).ensureDeletable(linkedAsset);

            // Act: the admin deletes the asset.
            // Assert: the delete is refused with a conflict, and the asset was not deleted.
            assertThatThrownBy(() -> service.deleteAsset(user, organizationId, assetId))
                    .isInstanceOf(ConflictException.class);
            verify(assetRepository, never()).delete(any(ComplianceAsset.class));
        }

        @Test
        @DisplayName("The finds that are part of the asset go back to review before the asset is deleted")
        void assetWithLinkedParts_setsThePartsBackToNewBeforeTheDelete() {
            // Arrange: the organization holds an active asset and a GitHub find reviewed as part of it.
            ComplianceAsset parentAsset = aStoredAsset(ComplianceAssetStatus.ACTIVE);
            ComplianceAsset part = ComplianceAsset.builder().id(UUID.randomUUID()).organizationId(organizationId)
                    .source(ComplianceAssetSource.GITHUB).resourceType(ComplianceAssetResourceType.GITHUB_REPOSITORY)
                    .discoveryStatus(ComplianceAssetDiscoveryStatus.LINKED).partOfId(parentAsset.getId())
                    .reviewNote("docs").reviewedById(user.getId()).build();
            theOrganizationHolds(parentAsset);
            when(assetRepository.findByOrganizationIdAndPartOfId(organizationId, assetId)).thenReturn(List.of(part));

            // Act: the admin deletes the asset.
            service.deleteAsset(user, organizationId, assetId);

            // Assert: the part is NEW again without parent or review, and was saved after the check, before the delete.
            assertThat(part.getDiscoveryStatus()).isEqualTo(ComplianceAssetDiscoveryStatus.NEW);
            assertThat(part.getPartOfId()).isNull();
            assertThat(part.getReviewNote()).isNull();
            assertThat(part.getReviewedById()).isNull();
            InOrder deleteOrder = inOrder(assetValidator, assetRepository);
            deleteOrder.verify(assetValidator).ensureDeletable(parentAsset);
            deleteOrder.verify(assetRepository).saveAllAndFlush(List.of(part));
            deleteOrder.verify(assetRepository).delete(parentAsset);
        }

        @Test
        @DisplayName("An asset without parts saves no parts and is deleted")
        void assetWithoutParts_savesNoParts() {
            // Arrange: the organization holds an active asset no find is part of.
            ComplianceAsset activeAsset = aStoredAsset(ComplianceAssetStatus.ACTIVE);
            theOrganizationHolds(activeAsset);
            when(assetRepository.findByOrganizationIdAndPartOfId(organizationId, assetId)).thenReturn(List.of());

            // Act: the admin deletes the asset.
            service.deleteAsset(user, organizationId, assetId);

            // Assert: no part was saved, and the asset was deleted.
            verify(assetRepository, never()).saveAllAndFlush(any());
            verify(assetRepository).delete(activeAsset);
        }
    }
}

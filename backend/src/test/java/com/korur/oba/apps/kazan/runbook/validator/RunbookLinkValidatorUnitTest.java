package com.korur.oba.apps.kazan.runbook.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceControlQueryService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.runbook.entity.Runbook;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins the link rules of a runbook: it implements only controls of its own organization and acts only on active
 * inventory assets of it, except an asset it already links.
 *
 * Bigger picture:
 * The runbook join tables carry no organization column, so a link that slipped past this check would show another
 * organization's control or asset as part of this organization's procedures in an audit.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-17
 * @updated 2026-12-17
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Runbook link rules")
class RunbookLinkValidatorUnitTest {

    // The organization the request acts in.
    private final UUID organizationId = UUID.randomUUID();

    // Answers which controls are controls of the organization.
    @Mock
    private ComplianceControlQueryService controlQueryService;

    // Answers which assets are active inventory assets of the organization.
    @Mock
    private ComplianceAssetQueryService assetQueryService;

    // Takes the refusal logs, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    // The validator under test.
    private RunbookLinkValidator validator;

    /**
     * Builds the validator over the mocked compliance reads before each test.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     */
    @BeforeEach
    void setUp() {
        validator = new RunbookLinkValidator(controlQueryService, assetQueryService, loggingService);
    }

    /**
     * Builds a control of the organization with the given ID.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param controlId the control ID
     * @return the control
     */
    private ComplianceControl aControl(UUID controlId) {
        return ComplianceControl.builder().id(controlId).organizationId(organizationId).build();
    }

    /**
     * Builds an asset of the organization with the given ID.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param assetId the asset ID
     * @return the asset
     */
    private ComplianceAsset anAsset(UUID assetId) {
        return ComplianceAsset.builder().id(assetId).organizationId(organizationId).build();
    }

    /**
     * Casts a thrown refusal to the project exception, to read its code and error values.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param exception the thrown exception
     * @return the same exception as a project exception
     */
    private static ApplicationException asApplicationException(Throwable exception) {
        return (ApplicationException) exception;
    }

    @Nested
    @DisplayName("Checking the controls a runbook implements")
    class EnsureControlsCanBeLinked {

        /**
         * Controls of the organization are returned, and an ID named twice is asked for once.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         */
        @Test
        @DisplayName("Controls of the organization are linked, and a control named twice counts once")
        void controlsOfTheOrganization_areReturnedOnce() {
            // Arrange: the request names one control twice and the organization has it.
            UUID controlId = UUID.randomUUID();
            ComplianceControl control = aControl(controlId);
            Set<UUID> askedOnce = new LinkedHashSet<>();
            askedOnce.add(controlId);
            when(controlQueryService.getEntitiesByIds(organizationId, askedOnce)).thenReturn(List.of(control));

            // Act: the controls are checked.
            List<ComplianceControl> controls = validator.ensureControlsCanBeLinked(organizationId,
                    List.of(controlId, controlId));

            // Assert: the control is linked once.
            assertThat(controls).containsExactly(control);
        }

        /**
         * A control the organization does not have refuses the write and is named in the error values.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         */
        @Test
        @DisplayName("A control of another organization refuses the write with KAZ_VAL_106 and names its ID")
        void foreignControl_isRefusedAndNamed() {
            // Arrange: of two controls, only one is a control of the organization.
            UUID ownControlId = UUID.randomUUID();
            UUID foreignControlId = UUID.randomUUID();
            Set<UUID> asked = new LinkedHashSet<>();
            asked.add(ownControlId);
            asked.add(foreignControlId);
            when(controlQueryService.getEntitiesByIds(organizationId, asked))
                    .thenReturn(List.of(aControl(ownControlId)));

            // Act and Assert: the write is refused, naming only the foreign control.
            assertThatThrownBy(() -> validator.ensureControlsCanBeLinked(organizationId,
                    List.of(ownControlId, foreignControlId)))
                    .isInstanceOf(ValidationException.class)
                    .satisfies(exception -> {
                        assertThat(asApplicationException(exception).getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.VAL_RUNBOOK_CONTROL_NOT_FOUND.getCode());
                        assertThat(asApplicationException(exception).getErrorValues())
                                .containsEntry("controlIds", List.of(foreignControlId));
                    });
        }

        /**
         * An empty list links no control and passes.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         */
        @Test
        @DisplayName("No controls link none")
        void noControls_linkNone() {
            // Arrange: the request names no control.
            List<UUID> controlIds = new ArrayList<>();

            // Act: the controls are checked.
            List<ComplianceControl> controls = validator.ensureControlsCanBeLinked(organizationId, controlIds);

            // Assert: nothing is linked.
            assertThat(controls).isEmpty();
        }
    }

    @Nested
    @DisplayName("Checking the assets a runbook acts on")
    class EnsureAssetsCanBeLinked {

        /**
         * A new link is accepted only for an active inventory asset of the organization.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         */
        @Test
        @DisplayName("An active inventory asset of the organization is linked, and an asset named twice counts once")
        void linkableAsset_isReturnedOnce() {
            // Arrange: a new runbook names one asset twice, and it may be linked.
            UUID assetId = UUID.randomUUID();
            ComplianceAsset asset = anAsset(assetId);
            Set<UUID> askedOnce = new LinkedHashSet<>();
            askedOnce.add(assetId);
            when(assetQueryService.getLinkableEntitiesByIds(organizationId, askedOnce)).thenReturn(List.of(asset));

            // Act: the assets are checked.
            List<ComplianceAsset> assets = validator.ensureAssetsCanBeLinked(organizationId, Runbook.builder().build(),
                    List.of(assetId, assetId));

            // Assert: the asset is linked once.
            assertThat(assets).containsExactly(asset);
        }

        /**
         * An asset the runbook already links stays without a new check, so a retired asset does not fail an edit.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         */
        @Test
        @DisplayName("An asset the runbook already links stays without a new check, even when it was retired since")
        void alreadyLinkedAsset_staysWithoutCheck() {
            // Arrange: the runbook links an asset that is no longer linkable, and the edit names it again.
            ComplianceAsset retiredAsset = anAsset(UUID.randomUUID());
            Runbook runbook = Runbook.builder().build();
            runbook.getAssets().add(retiredAsset);

            // Act: the assets are checked.
            List<ComplianceAsset> assets = validator.ensureAssetsCanBeLinked(organizationId, runbook,
                    List.of(retiredAsset.getId()));

            // Assert: the asset stays and the compliance domain was not asked.
            assertThat(assets).containsExactly(retiredAsset);
            verifyNoInteractions(assetQueryService);
        }

        /**
         * A new asset that may not be linked refuses the write and is named in the error values.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         */
        @Test
        @DisplayName("An asset that is no active inventory asset of the organization refuses the write with "
                + "KAZ_VAL_107 and names its ID")
        void unlinkableAsset_isRefusedAndNamed() {
            // Arrange: the asset is of another organization, so it is not among the linkable ones.
            UUID foreignAssetId = UUID.randomUUID();
            Set<UUID> asked = new LinkedHashSet<>();
            asked.add(foreignAssetId);
            when(assetQueryService.getLinkableEntitiesByIds(organizationId, asked)).thenReturn(new ArrayList<>());

            // Act and Assert: the write is refused, naming the asset.
            assertThatThrownBy(() -> validator.ensureAssetsCanBeLinked(organizationId, Runbook.builder().build(),
                    List.of(foreignAssetId)))
                    .isInstanceOf(ValidationException.class)
                    .satisfies(exception -> {
                        assertThat(asApplicationException(exception).getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.VAL_RUNBOOK_ASSET_NOT_LINKABLE.getCode());
                        assertThat(asApplicationException(exception).getErrorValues())
                                .containsEntry("assetIds", List.of(foreignAssetId));
                    });
            verify(assetQueryService).getLinkableEntitiesByIds(organizationId, asked);
        }

        /**
         * An empty list links no asset without asking the compliance domain.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         */
        @Test
        @DisplayName("No assets link none without a read")
        void noAssets_linkNoneWithoutRead() {
            // Arrange: the request names no asset.
            List<UUID> assetIds = new ArrayList<>();

            // Act: the assets are checked.
            List<ComplianceAsset> assets = validator.ensureAssetsCanBeLinked(organizationId,
                    Runbook.builder().build(), assetIds);

            // Assert: nothing is linked and the compliance domain was not asked.
            assertThat(assets).isEmpty();
            verifyNoInteractions(assetQueryService);
        }
    }
}

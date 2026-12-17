package com.korur.oba.apps.kazan.runbook.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceControlQueryService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.runbook.constant.RunbookConstant;
import com.korur.oba.apps.kazan.runbook.constant.RunbookExceptionLogConstant;
import com.korur.oba.apps.kazan.runbook.entity.Runbook;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Checks the compliance records a runbook links to: every control must be a control of the runbook's organization,
 * and every asset an active inventory asset of it, or an asset the runbook already links.
 *
 * Bigger picture:
 * The runbook join tables carry no organization column, so this check is the only guard against a runbook naming
 * another organization's control or asset. The compliance domain is read only through its query services. It is
 * kept apart from {@link RunbookValidator}, so the plain existence check of a runbook stays free of the compliance
 * domain, as {@link com.korur.oba.apps.kazan.vulnerability.validator.VulnerabilityLinkValidator} is on the
 * vulnerability side.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-17
 * @updated 2026-12-17
 */
@Component
@RequiredArgsConstructor
public class RunbookLinkValidator {

    // Prefix that tags every log line of this validator.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(RunbookLinkValidator.class);

    // Reads the organization's controls across the domain boundary, never its repository.
    private final ComplianceControlQueryService controlQueryService;

    // Reads the organization's linkable assets across the domain boundary, never its repository.
    private final ComplianceAssetQueryService assetQueryService;

    // Logs each refusal before it is thrown.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Ensures every ID names a control of the organization and returns those controls. Duplicate IDs count once.
     *
     * Bigger picture:
     * Controls are deleted for good, so a control the organization has is a live one. The refused IDs travel in the
     * error values, so the client can mark them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param organizationId organization of the request
     * @param controlIds     the control IDs the runbook should implement, possibly with duplicates
     * @return the controls to link, by control number; empty for no IDs
     * @throws ValidationException with {@link ExceptionDomainKazanError#VAL_RUNBOOK_CONTROL_NOT_FOUND} if an ID is
     *         unknown or of another organization, naming the IDs under {@code controlIds}
     */
    public List<ComplianceControl> ensureControlsCanBeLinked(UUID organizationId, Collection<UUID> controlIds) {
        // A repeated ID names the same control, so each one is checked once.
        Set<UUID> wantedControls = new LinkedHashSet<>(controlIds);
        // Read the controls of the organization among them; a foreign or unknown ID is absent from the answer.
        List<ComplianceControl> controls = controlQueryService.getEntitiesByIds(organizationId, wantedControls);
        // Refuse the whole write when one of them is no control of the organization.
        refuseMissingControls(organizationId, wantedControls, controls);
        return controls;
    }

    /**
     * Purpose:
     * Ensures every ID may be linked to the runbook as an asset it acts on and returns those assets. Duplicate IDs
     * count once.
     *
     * Bigger picture:
     * An asset the runbook already links stays accepted even when it was retired since, so an edit of the steps does
     * not fail on a link that was valid when it was made. Every other ID must be an active inventory asset of the
     * organization, read through {@link ComplianceAssetQueryService#getLinkableEntitiesByIds}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param organizationId organization of the request
     * @param runbook        the runbook the assets will be linked to; a new one links none yet
     * @param assetIds       the asset IDs the runbook should act on, possibly with duplicates
     * @return the assets to link: those already linked that stay, then the new ones by number; empty for no IDs
     * @throws ValidationException with {@link ExceptionDomainKazanError#VAL_RUNBOOK_ASSET_NOT_LINKABLE} if an ID is
     *         unknown, of another organization, outside the inventory or a retired asset not linked yet, naming the
     *         IDs under {@code assetIds}
     */
    public List<ComplianceAsset> ensureAssetsCanBeLinked(UUID organizationId, Runbook runbook,
                                                         Collection<UUID> assetIds) {
        // A repeated ID names the same asset, so each one is checked once.
        Set<UUID> wantedAssets = new LinkedHashSet<>(assetIds);
        // The assets the runbook already links and keeps need no new check; the rest are new links.
        List<ComplianceAsset> linkedAssetsThatStay = selectLinkedAssetsThatStay(runbook, wantedAssets);
        // Read which of the new ones are active inventory assets of the organization.
        List<ComplianceAsset> linkableNewAssets = findLinkableNewAssets(organizationId, wantedAssets);
        // Refuse the whole write when one of them is unknown, foreign, outside the inventory or retired.
        refuseUnlinkableAssets(organizationId, wantedAssets, linkableNewAssets);
        linkedAssetsThatStay.addAll(linkableNewAssets);
        return linkedAssetsThatStay;
    }

    /**
     * Throws the refusal that names the wanted IDs no control of the organization was found for, when there are
     * any.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param organizationId organization of the request, for the log
     * @param wantedControls the wanted IDs, each once
     * @param controls       the controls of the organization found among them
     * @throws ValidationException if an ID names no control of the organization
     */
    private void refuseMissingControls(UUID organizationId, Set<UUID> wantedControls,
                                       List<ComplianceControl> controls) {
        // Every wanted ID was found, so the whole replace may go ahead.
        if (controls.size() == wantedControls.size()) {
            return;
        }
        Set<UUID> missingControls = new LinkedHashSet<>(wantedControls);
        // What stays after taking out every control found is what the client must fix.
        for (ComplianceControl control : controls) {
            missingControls.remove(control.getId());
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, RunbookExceptionLogConstant.CONTROLS_NOT_FOUND,
                missingControls, organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_RUNBOOK_CONTROL_NOT_FOUND,
                Map.of(RunbookConstant.FIELD_CONTROL_IDS, new ArrayList<>(missingControls)));
    }

    /**
     * Takes the assets the runbook links today that the request names again out of the wanted IDs and returns them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param runbook      the runbook
     * @param wantedAssets the wanted IDs, each once; left holding only the IDs of new links
     * @return the linked assets that stay
     */
    private List<ComplianceAsset> selectLinkedAssetsThatStay(Runbook runbook, Set<UUID> wantedAssets) {
        List<ComplianceAsset> linkedAssetsThatStay = new ArrayList<>();
        // A linked asset the request names again stays, whatever its status today, and needs no new check.
        for (ComplianceAsset linkedAsset : runbook.getAssets()) {
            if (wantedAssets.remove(linkedAsset.getId())) {
                linkedAssetsThatStay.add(linkedAsset);
            }
        }
        return linkedAssetsThatStay;
    }

    /**
     * Reads the active inventory assets of the organization among the IDs of new links, by number.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param organizationId organization of the request
     * @param newAssets      the IDs of the new links
     * @return the linkable assets found
     */
    private List<ComplianceAsset> findLinkableNewAssets(UUID organizationId, Set<UUID> newAssets) {
        // No new link means nothing to check, so the compliance domain is not asked.
        if (newAssets.isEmpty()) {
            return new ArrayList<>();
        }
        return assetQueryService.getLinkableEntitiesByIds(organizationId, newAssets);
    }

    /**
     * Throws the refusal that names the new IDs no linkable asset was found for, when there are any.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param organizationId    organization of the request, for the log
     * @param newAssets         the IDs of the new links
     * @param linkableNewAssets the linkable assets found among them
     * @throws ValidationException if a new ID may not be linked
     */
    private void refuseUnlinkableAssets(UUID organizationId, Set<UUID> newAssets,
                                        List<ComplianceAsset> linkableNewAssets) {
        // Every new ID may be linked, so the whole replace may go ahead.
        if (linkableNewAssets.size() == newAssets.size()) {
            return;
        }
        Set<UUID> refusedAssets = new LinkedHashSet<>(newAssets);
        // What stays after taking out every linkable asset is what the client must fix.
        for (ComplianceAsset asset : linkableNewAssets) {
            refusedAssets.remove(asset.getId());
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, RunbookExceptionLogConstant.ASSETS_NOT_LINKABLE,
                refusedAssets, organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_RUNBOOK_ASSET_NOT_LINKABLE,
                Map.of(RunbookConstant.FIELD_ASSET_IDS, new ArrayList<>(refusedAssets)));
    }
}

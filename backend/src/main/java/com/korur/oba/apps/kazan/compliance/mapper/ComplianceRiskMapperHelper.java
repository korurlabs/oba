package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceLinkReplacementInternal;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceLinkSetReplacer;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceRiskLinkValidator;
import com.korur.oba.apps.kazan.vulnerability.entity.Vulnerability;

/**
 * Purpose:
 * Resolves the asset, control and vulnerability IDs of a risk write to entities
 * and applies them to the risk's link sets.
 *
 * Bigger picture:
 * {@link ComplianceRiskMapper} maps only the fields a client owns and ignores the
 * links, which a risk create sets once (its assets) and a risk update replaces as full
 * sets from the same body. This helper does the relational part for
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceRiskServiceImpl}, so the
 * service makes one call per link set. The IDs are checked against the organization
 * by {@link ComplianceAssetValidator} and, for controls and vulnerabilities,
 * {@link ComplianceRiskLinkValidator}, which refuse the whole replace
 * when one ID is foreign; the helper only changes the managed sets in place, never
 * replaces them, so Hibernate writes only the join rows that differ.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-09
 */
@Component
@RequiredArgsConstructor
public class ComplianceRiskMapperHelper {

    // Resolves asset IDs to assets of the organization and refuses foreign ones.
    private final ComplianceAssetValidator assetValidator;

    // Resolves control IDs to controls of the organization and vulnerability IDs to live vulnerabilities of the
    // organization, and refuses the others.
    private final ComplianceRiskLinkValidator riskLinkValidator;

    // Makes a link set hold exactly the wanted entities and counts the links added and removed.
    private final ComplianceLinkSetReplacer linkSetReplacer;

    /**
     * Purpose:
     * Replaces the assets a risk is a scenario on with the requested ones.
     *
     * Bigger picture:
     * The asset call of a risk create and of a risk update. The IDs are resolved
     * by {@link ComplianceAssetValidator#ensureAssetsExist}, which collapses duplicates
     * and refuses the whole replace naming the IDs that are no asset of the
     * organization. Then the unwanted links are removed 
     * and the missing ones added , so the risk ends up with
     * exactly the requested assets.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request, which every asset must belong to
     * @param risk the risk whose managed asset set is changed in place; may be new and unsaved
     * @param assetIds the requested asset IDs, possibly with duplicates
     * @return the linked assets and how many links were added and removed, as a
     *         {@link ComplianceLinkReplacementInternal}
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException if an ID is no asset of
     *         the organization
     */
    public ComplianceLinkReplacementInternal<ComplianceAsset> replaceAssets(UUID organizationId, ComplianceRisk risk,
                                                                    List<UUID> assetIds) {
        // Resolve the requested assets in the organization;
        // duplicates collapse and an unknown ID refuses the whole replace.
        List<ComplianceAsset> assets = assetValidator.ensureAssetsExist(organizationId, assetIds);
        // Make the risk's assets exactly the wanted ones;
        // a kept link stays untouched, so its join row is not rewritten.
        return linkSetReplacer.replace(risk.getAssets(), assets, ComplianceAsset::getId);
    }

    /**
     * Purpose:
     * Replaces the controls chosen to treat a risk with the requested ones.
     *
     * Bigger picture:
     * One of the calls a risk update makes. The IDs are resolved by
     * {@link ComplianceRiskLinkValidator#ensureControlsExist}, which collapses duplicates
     * and refuses the whole replace naming the IDs that are no control of the
     * organization. The requirements of the risk are never stored: they follow from the
     * requirements these controls meet.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId the organization of the request, which every control must belong to
     * @param risk the risk whose managed control set is changed in place
     * @param controlIds the requested control IDs, possibly with duplicates
     * @return the linked controls and how many links were added and removed, as a
     *         {@link ComplianceLinkReplacementInternal}
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException if an ID is no
     *         control of the organization
     */
    public ComplianceLinkReplacementInternal<ComplianceControl> replaceControls(UUID organizationId,
                                                                        ComplianceRisk risk,
                                                                        List<UUID> controlIds) {
        // Resolve the requested controls in the organization;
        // duplicates collapse and an unknown or foreign ID refuses the whole replace.
        List<ComplianceControl> controls = riskLinkValidator.ensureControlsExist(organizationId, controlIds);
        // Make the risk's controls exactly the wanted ones;
        // a kept link stays untouched, so its join row is not rewritten.
        return linkSetReplacer.replace(risk.getControls(), controls, ComplianceControl::getId);
    }

    /**
     * Purpose:
     * Replaces the vulnerabilities a risk is linked to with the requested ones.
     *
     * Bigger picture:
     * The vulnerability call of a risk update. The IDs are resolved by
     * {@link ComplianceRiskLinkValidator#ensureVulnerabilitiesExist}, which collapses
     * duplicates and refuses the whole replace naming the IDs that are no live
     * vulnerability of the organization, so a risk never points at a deleted or foreign
     * vulnerability.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization of the request, which every vulnerability must belong to
     * @param risk the risk whose managed vulnerability set is changed in place
     * @param vulnerabilityIds the requested vulnerability IDs, possibly with duplicates
     * @return the linked vulnerabilities and how many links were added and removed, as a
     *         {@link ComplianceLinkReplacementInternal}
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException if an ID is no live
     *         vulnerability of the organization
     */
    public ComplianceLinkReplacementInternal<Vulnerability> replaceVulnerabilities(UUID organizationId,
                                                                                   ComplianceRisk risk,
                                                                                   List<UUID> vulnerabilityIds) {
        // Resolve the requested vulnerabilities in the organization;
        // duplicates collapse and an unknown ID refuses the whole replace.
        List<Vulnerability> vulnerabilities = riskLinkValidator.ensureVulnerabilitiesExist(organizationId,
                vulnerabilityIds);
        // Make the risk's vulnerabilities exactly the wanted ones;
        // a kept link stays untouched, so its join row is not rewritten.
        return linkSetReplacer.replace(risk.getVulnerabilities(), vulnerabilities, Vulnerability::getId);
    }
}

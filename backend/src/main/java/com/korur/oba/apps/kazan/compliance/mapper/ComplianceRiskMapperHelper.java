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
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceLinkSetReplacer;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceRiskLinkValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceRiskValidator;
import com.korur.oba.apps.kazan.vulnerability.entity.Vulnerability;

/**
 * Purpose:
 * Resolves the asset, requirement and vulnerability IDs of a risk write to entities
 * and applies them to the risk's link sets.
 *
 * Bigger picture:
 * {@link ComplianceRiskMapper} maps only the fields a client owns and ignores the
 * links, which a risk create sets once (its assets) and a risk update replaces as full
 * sets from the same body. This helper does the relational part for
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceRiskServiceImpl}, so the
 * service makes one call per link set. The IDs are checked against the organization
 * by {@link ComplianceAssetValidator}, {@link ComplianceRiskValidator} and, for
 * vulnerabilities, {@link ComplianceRiskLinkValidator}, which refuse the whole replace
 * when one ID is foreign; the helper only changes the managed sets in place, never
 * replaces them, so Hibernate writes only the join rows that differ.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
@Component
@RequiredArgsConstructor
public class ComplianceRiskMapperHelper {

    // Resolves asset IDs to assets of the organization and refuses foreign ones.
    private final ComplianceAssetValidator assetValidator;

    // Resolves requirement IDs in the catalogue.
    private final ComplianceRiskValidator riskValidator;

    // Resolves vulnerability IDs to live vulnerabilities of the organization and refuses the others.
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
     * Replaces the requirements a risk is linked to with the requested ones, across all
     * frameworks.
     *
     * Bigger picture:
     * One of the calls a risk update makes. The IDs are resolved by
     * {@link ComplianceRiskValidator#ensureRequirementsExist}, which collapses duplicates
     * and refuses the whole replace naming the IDs that are no requirement of the
     * catalogue. The list is the full set of every framework, so a requirement missing
     * from it is unlinked whatever its framework; the controls a risk is treated by are
     * derived from these requirements.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request, for the log of a refusal
     * @param risk the risk whose managed requirement set is changed in place
     * @param requirementIds the requested requirement IDs, possibly with duplicates
     * @return the linked requirements and how many links were added and removed, as a
     *         {@link ComplianceLinkReplacementInternal}
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException if an ID is no
     *         requirement of the catalogue
     */
    public ComplianceLinkReplacementInternal<ComplianceRequirement> replaceRequirements(UUID organizationId,
                                                                                ComplianceRisk risk,
                                                                                List<UUID> requirementIds) {
        // Resolve the requested requirements in the catalogue;
        // duplicates collapse and an unknown ID refuses the whole replace.
        List<ComplianceRequirement> requirements = riskValidator.ensureRequirementsExist(requirementIds, risk.getId(),
                organizationId);
        // Make the risk's requirements exactly the wanted ones;
        // a kept link stays untouched, so its join row is not rewritten.
        return linkSetReplacer.replace(risk.getRequirements(), requirements, ComplianceRequirement::getId);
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

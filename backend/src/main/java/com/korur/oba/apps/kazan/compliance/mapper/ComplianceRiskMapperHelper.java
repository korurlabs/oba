package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceFramework;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceRiskValidator;
import com.korur.oba.apps.kazan.vulnerability.entity.Vulnerability;

/**
 * Purpose:
 * Resolves the asset, requirement and vulnerability IDs of a risk write to entities
 * and applies them to the risk's link sets.
 *
 * Bigger picture:
 * {@link ComplianceRiskMapper} maps only the fields a client owns and ignores the
 * links, which a risk create sets once (its assets) and which change afterwards only
 * through their own endpoints. This helper does the relational part for
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceRiskServiceImpl} and
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceRiskLinkServiceImpl}, so each
 * of them makes one call per link set. The IDs are checked against the organization
 * by {@link ComplianceAssetValidator} and {@link ComplianceRiskValidator}, which refuse
 * the whole replace when one ID is foreign; the helper only changes the managed sets
 * in place, never replaces them, so Hibernate writes only the join rows that differ.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Component
@RequiredArgsConstructor
public class ComplianceRiskMapperHelper {

    // Resolves asset IDs to assets of the organization and refuses foreign ones.
    private final ComplianceAssetValidator assetValidator;

    // Resolves requirement IDs within one framework and vulnerability IDs within the organization.
    private final ComplianceRiskValidator riskValidator;

    /**
     * Purpose:
     * Replaces the assets a risk is a scenario on with the requested ones.
     *
     * Bigger picture:
     * The one call a risk create and the risk asset replace make. The IDs are resolved
     * by {@link ComplianceAssetValidator#ensureAssetsExist}, which collapses duplicates
     * and refuses the whole replace naming the IDs that are no asset of the
     * organization. Then the unwanted links are removed ({@link #removeUnwantedAssets})
     * and the missing ones added ({@link #addMissingAssets}), so the risk ends up with
     * exactly the requested assets.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request, which every asset must belong to
     * @param risk the risk whose managed asset set is changed in place; may be new and unsaved
     * @param assetIds the requested asset IDs, possibly with duplicates
     * @return the linked assets and how many links were added and removed, as a {@link ComplianceLinkReplacement}
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException if an ID is no asset of
     *         the organization
     */
    public ComplianceLinkReplacement<ComplianceAsset> replaceAssets(UUID organizationId, ComplianceRisk risk,
                                                                    List<UUID> assetIds) {
        // 1. Resolve the requested assets in the organization
        List<ComplianceAsset> assets = assetValidator.ensureAssetsExist(organizationId, assetIds);

        // 2. Remove the links that are not wanted
        int removed = removeUnwantedAssets(risk, assets);

        // 3. Add the wanted links the risk does not have yet
        int added = addMissingAssets(risk, assets);

        return new ComplianceLinkReplacement<>(assets, added, removed);
    }

    /**
     * Purpose:
     * Replaces the risk's links to the requirements of one framework with the requested ones.
     *
     * Bigger picture:
     * The one call the risk requirement replace makes. The IDs are resolved by
     * {@link ComplianceRiskValidator#ensureRequirementsInFramework}, which collapses
     * duplicates and refuses the whole replace naming the IDs that are no requirement of
     * the framework. Links to requirements of other frameworks stay, so a client that
     * edits one framework never drops another's links; the controls a risk is treated by
     * are derived from these requirements.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request, for the log of a refusal
     * @param risk the risk whose managed requirement set is changed in place
     * @param framework the framework whose links are replaced
     * @param requirementIds the requested requirement IDs, possibly with duplicates
     * @return the linked requirements of the framework and how many links were added and removed, as a
     *         {@link ComplianceLinkReplacement}
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException if an ID is no
     *         requirement of the framework
     */
    public ComplianceLinkReplacement<ComplianceRequirement> replaceRequirements(UUID organizationId,
                                                                                ComplianceRisk risk,
                                                                                ComplianceFramework framework,
                                                                                List<UUID> requirementIds) {
        // 1. Resolve the requested requirements in the framework
        List<ComplianceRequirement> requirements = riskValidator.ensureRequirementsInFramework(framework,
                requirementIds, risk.getId(), organizationId);

        // 2. Remove the framework's links that are not wanted
        int removed = removeUnwantedRequirements(risk, framework, requirements);

        // 3. Add the wanted links the risk does not have yet
        int added = addMissingRequirements(risk, requirements);

        return new ComplianceLinkReplacement<>(requirements, added, removed);
    }

    /**
     * Purpose:
     * Replaces the vulnerabilities a risk is linked to with the requested ones.
     *
     * Bigger picture:
     * The one call the risk vulnerability replace makes. The IDs are resolved by
     * {@link ComplianceRiskValidator#ensureVulnerabilitiesExist}, which collapses
     * duplicates and refuses the whole replace naming the IDs that are no live
     * vulnerability of the organization, so a risk never points at a deleted or foreign
     * vulnerability.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request, which every vulnerability must belong to
     * @param risk the risk whose managed vulnerability set is changed in place
     * @param vulnerabilityIds the requested vulnerability IDs, possibly with duplicates
     * @return the linked vulnerabilities and how many links were added and removed, as a
     *         {@link ComplianceLinkReplacement}
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException if an ID is no live
     *         vulnerability of the organization
     */
    public ComplianceLinkReplacement<Vulnerability> replaceVulnerabilities(UUID organizationId, ComplianceRisk risk,
                                                                           List<UUID> vulnerabilityIds) {
        // 1. Resolve the requested vulnerabilities in the organization
        List<Vulnerability> vulnerabilities = riskValidator.ensureVulnerabilitiesExist(organizationId,
                vulnerabilityIds);

        // 2. Remove the links that are not wanted
        int removed = removeUnwantedVulnerabilities(risk, vulnerabilities);

        // 3. Add the wanted links the risk does not have yet
        int added = addMissingVulnerabilities(risk, vulnerabilities);

        return new ComplianceLinkReplacement<>(vulnerabilities, added, removed);
    }

    /**
     * Purpose:
     * Removes the risk's links to assets that are not wanted.
     *
     * Bigger picture:
     * First half of {@link #replaceAssets}. The wanted links stay as they are, so their
     * join rows are not rewritten.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param risk the risk whose managed asset set is changed in place
     * @param assets the wanted assets
     * @return how many links were removed
     */
    private int removeUnwantedAssets(ComplianceRisk risk, List<ComplianceAsset> assets) {
        // 1. Collect the wanted IDs
        Set<UUID> wanted = new HashSet<>();
        // Goal: compare links by ID. We note the ID of every wanted asset so a lookup is quick.
        for (ComplianceAsset asset : assets) {
            wanted.add(asset.getId());
        }

        // 2. Walk the current links and drop the unwanted ones
        int removed = 0;
        // Goal: after a save the risk is a scenario on exactly the assets the admin picked.
        // We walk every asset the risk is linked to now, with an iterator so we can remove while walking.
        Iterator<ComplianceAsset> current = risk.getAssets().iterator();
        while (current.hasNext()) {
            ComplianceAsset linked = current.next();
            // An asset the admin no longer picked must go, so the risk stops showing on that asset.
            if (!wanted.contains(linked.getId())) {
                // Remove it from the managed set; Hibernate deletes its join row on flush.
                current.remove();
                removed++;
            }
        }
        return removed;
    }

    /**
     * Purpose:
     * Adds the wanted assets the risk is not linked to yet.
     *
     * Bigger picture:
     * Second half of {@link #replaceAssets}, run after {@link #removeUnwantedAssets}, so
     * the risk then holds exactly the wanted assets. An asset already linked is matched
     * by ID and not added again.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param risk the risk whose managed asset set is changed in place
     * @param assets the wanted assets
     * @return how many links were added
     */
    private int addMissingAssets(ComplianceRisk risk, List<ComplianceAsset> assets) {
        // 1. Collect the IDs the risk is linked to now
        Set<UUID> linked = new HashSet<>();
        // Goal: never link the same asset twice. We note the ID of every asset the risk is on now.
        for (ComplianceAsset asset : risk.getAssets()) {
            linked.add(asset.getId());
        }

        // 2. Add each wanted asset that is not linked yet
        int added = 0;
        // Goal: the risk is a scenario on every asset the admin picked. We walk the wanted assets in order.
        for (ComplianceAsset asset : assets) {
            // Only an asset without a link yet is added; a kept link stays as it is, so its join row is not rewritten.
            if (!linked.contains(asset.getId())) {
                risk.getAssets().add(asset);
                linked.add(asset.getId());
                added++;
            }
        }
        return added;
    }

    /**
     * Purpose:
     * Removes the risk's links to requirements of the framework that are not wanted.
     *
     * Bigger picture:
     * First half of {@link #replaceRequirements}. Links to requirements of other
     * frameworks are skipped, since a save only ever covers one framework. The wanted
     * links stay as they are, so their join rows are not rewritten.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param risk the risk whose managed requirement set is changed in place
     * @param framework the framework whose links are replaced
     * @param requirements the wanted requirements of the framework
     * @return how many links were removed
     */
    private int removeUnwantedRequirements(ComplianceRisk risk, ComplianceFramework framework,
                                           List<ComplianceRequirement> requirements) {
        // 1. Collect the wanted IDs
        Set<UUID> wanted = new HashSet<>();
        // Goal: compare links by ID. We note the ID of every wanted requirement so a lookup is quick.
        for (ComplianceRequirement requirement : requirements) {
            wanted.add(requirement.getId());
        }

        // 2. Walk the current links and drop the unwanted ones of this framework
        int removed = 0;
        // Goal: after a save the risk is linked to exactly the requirements the admin ticked in this framework.
        // We walk every requirement the risk is linked to now, with an iterator so we can remove while walking.
        Iterator<ComplianceRequirement> current = risk.getRequirements().iterator();
        while (current.hasNext()) {
            ComplianceRequirement linked = current.next();
            // A link to a requirement of another framework is not part of this save, so we leave it alone.
            if (!linked.getFramework().getId().equals(framework.getId())) {
                // Skip it: the admin edits one framework at a time, and the other frameworks keep their links.
                continue;
            }
            // A link of this framework that the admin no longer ticked must go, so its controls stop treating the risk.
            if (!wanted.contains(linked.getId())) {
                // Remove it from the managed set; Hibernate deletes its join row on flush.
                current.remove();
                removed++;
            }
        }
        return removed;
    }

    /**
     * Purpose:
     * Adds the wanted requirements the risk is not linked to yet.
     *
     * Bigger picture:
     * Second half of {@link #replaceRequirements}, run after
     * {@link #removeUnwantedRequirements}, so the risk then holds exactly the wanted
     * requirements of the framework next to its links to other frameworks. A
     * requirement already linked is matched by ID and not added again.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param risk the risk whose managed requirement set is changed in place
     * @param requirements the wanted requirements of the framework
     * @return how many links were added
     */
    private int addMissingRequirements(ComplianceRisk risk, List<ComplianceRequirement> requirements) {
        // 1. Collect the IDs the risk is linked to now
        Set<UUID> linked = new HashSet<>();
        // Goal: never link the same requirement twice. We note the ID of every requirement the risk is linked to now.
        for (ComplianceRequirement requirement : risk.getRequirements()) {
            linked.add(requirement.getId());
        }

        // 2. Add each wanted requirement that is not linked yet
        int added = 0;
        // Goal: the risk is linked to every requirement the admin ticked. We walk the wanted requirements in order.
        for (ComplianceRequirement requirement : requirements) {
            // Only a requirement without a link yet is added; a kept link stays as it is, so its join row is not rewritten.
            if (!linked.contains(requirement.getId())) {
                risk.getRequirements().add(requirement);
                linked.add(requirement.getId());
                added++;
            }
        }
        return added;
    }

    /**
     * Purpose:
     * Removes the risk's links to vulnerabilities that are not wanted.
     *
     * Bigger picture:
     * First half of {@link #replaceVulnerabilities}. The wanted links stay as they are,
     * so their join rows are not rewritten.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param risk the risk whose managed vulnerability set is changed in place
     * @param vulnerabilities the wanted vulnerabilities
     * @return how many links were removed
     */
    private int removeUnwantedVulnerabilities(ComplianceRisk risk, List<Vulnerability> vulnerabilities) {
        // 1. Collect the wanted IDs
        Set<UUID> wanted = new HashSet<>();
        // Goal: compare links by ID. We note the ID of every wanted vulnerability so a lookup is quick.
        for (Vulnerability vulnerability : vulnerabilities) {
            wanted.add(vulnerability.getId());
        }

        // 2. Walk the current links and drop the unwanted ones
        int removed = 0;
        // Goal: after a save the risk is linked to exactly the vulnerabilities the admin picked.
        // We walk every vulnerability the risk is linked to now, with an iterator so we can remove while walking.
        Iterator<Vulnerability> current = risk.getVulnerabilities().iterator();
        while (current.hasNext()) {
            Vulnerability linked = current.next();
            // A vulnerability the admin no longer picked must go, so the risk stops citing it.
            if (!wanted.contains(linked.getId())) {
                // Remove it from the managed set; Hibernate deletes its join row on flush.
                current.remove();
                removed++;
            }
        }
        return removed;
    }

    /**
     * Purpose:
     * Adds the wanted vulnerabilities the risk is not linked to yet.
     *
     * Bigger picture:
     * Second half of {@link #replaceVulnerabilities}, run after
     * {@link #removeUnwantedVulnerabilities}, so the risk then holds exactly the wanted
     * vulnerabilities. A vulnerability already linked is matched by ID and not added
     * again.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param risk the risk whose managed vulnerability set is changed in place
     * @param vulnerabilities the wanted vulnerabilities
     * @return how many links were added
     */
    private int addMissingVulnerabilities(ComplianceRisk risk, List<Vulnerability> vulnerabilities) {
        // 1. Collect the IDs the risk is linked to now
        Set<UUID> linked = new HashSet<>();
        // Goal: never link the same vulnerability twice. We note the ID of every vulnerability the risk cites now.
        for (Vulnerability vulnerability : risk.getVulnerabilities()) {
            linked.add(vulnerability.getId());
        }

        // 2. Add each wanted vulnerability that is not linked yet
        int added = 0;
        // Goal: the risk cites every vulnerability the admin picked. We walk the wanted vulnerabilities in order.
        for (Vulnerability vulnerability : vulnerabilities) {
            // Only a vulnerability without a link yet is added; a kept link stays as it is, so its join row is not
            // rewritten.
            if (!linked.contains(vulnerability.getId())) {
                risk.getVulnerabilities().add(vulnerability);
                linked.add(vulnerability.getId());
                added++;
            }
        }
        return added;
    }
}

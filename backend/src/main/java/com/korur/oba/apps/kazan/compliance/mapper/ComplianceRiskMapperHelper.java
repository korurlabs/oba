package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceRiskConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceRiskExceptionLogConstant;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceLinkReplacementInternal;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceRiskValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.vulnerability.entity.Vulnerability;
import com.korur.oba.apps.kazan.vulnerability.service.VulnerabilityQueryService;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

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
 * vulnerabilities, {@link #ensureVulnerabilitiesExist}, which refuse the whole replace
 * when one ID is foreign; the helper only changes the managed sets in place, never
 * replaces them, so Hibernate writes only the join rows that differ.
 *
 * The vulnerability check lives here and not in {@link ComplianceRiskValidator}
 * because the vulnerability domain reads risks through the risk query service, which
 * uses that validator: a validator reading vulnerabilities would close a bean cycle.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
@Component
@RequiredArgsConstructor
public class ComplianceRiskMapperHelper {

    // Prefix that tags every log line of this helper.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceRiskMapperHelper.class);

    // Resolves asset IDs to assets of the organization and refuses foreign ones.
    private final ComplianceAssetValidator assetValidator;

    // Resolves requirement IDs in the catalogue.
    private final ComplianceRiskValidator riskValidator;

    // Reads live vulnerabilities of the organization across the domain boundary, never its repository.
    private final VulnerabilityQueryService vulnerabilityQueryService;

    // Logs a refused vulnerability replace before it is thrown.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Replaces the assets a risk is a scenario on with the requested ones.
     *
     * Bigger picture:
     * The asset call of a risk create and of a risk update. The IDs are resolved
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
     * @return the linked assets and how many links were added and removed, as a
     *         {@link ComplianceLinkReplacementInternal}
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException if an ID is no asset of
     *         the organization
     */
    public ComplianceLinkReplacementInternal<ComplianceAsset> replaceAssets(UUID organizationId, ComplianceRisk risk,
                                                                    List<UUID> assetIds) {
        // 1. Resolve the requested assets in the organization
        List<ComplianceAsset> assets = assetValidator.ensureAssetsExist(organizationId, assetIds);

        // 2. Remove the links that are not wanted
        int removed = removeUnwantedAssets(risk, assets);

        // 3. Add the wanted links the risk does not have yet
        int added = addMissingAssets(risk, assets);

        return new ComplianceLinkReplacementInternal<>(assets, added, removed);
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
        // 1. Resolve the requested requirements in the catalogue
        List<ComplianceRequirement> requirements = riskValidator.ensureRequirementsExist(requirementIds, risk.getId(),
                organizationId);

        // 2. Remove the links that are not wanted
        int removed = removeUnwantedRequirements(risk, requirements);

        // 3. Add the wanted links the risk does not have yet
        int added = addMissingRequirements(risk, requirements);

        return new ComplianceLinkReplacementInternal<>(requirements, added, removed);
    }

    /**
     * Purpose:
     * Replaces the vulnerabilities a risk is linked to with the requested ones.
     *
     * Bigger picture:
     * The vulnerability call of a risk update. The IDs are resolved by
     * {@link #ensureVulnerabilitiesExist}, which collapses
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
     *         {@link ComplianceLinkReplacementInternal}
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException if an ID is no live
     *         vulnerability of the organization
     */
    public ComplianceLinkReplacementInternal<Vulnerability> replaceVulnerabilities(UUID organizationId,
                                                                                   ComplianceRisk risk,
                                                                                   List<UUID> vulnerabilityIds) {
        // 1. Resolve the requested vulnerabilities in the organization
        List<Vulnerability> vulnerabilities = ensureVulnerabilitiesExist(organizationId, vulnerabilityIds);

        // 2. Remove the links that are not wanted
        int removed = removeUnwantedVulnerabilities(risk, vulnerabilities);

        // 3. Add the wanted links the risk does not have yet
        int added = addMissingVulnerabilities(risk, vulnerabilities);

        return new ComplianceLinkReplacementInternal<>(vulnerabilities, added, removed);
    }

    /**
     * Purpose:
     * Ensures every ID is a live vulnerability of the organization and returns those vulnerabilities by number.
     * Duplicate IDs count once.
     *
     * Bigger picture:
     * First step of {@link #replaceVulnerabilities}, so a link never points at a vulnerability of another
     * organization or a deleted one; the join table carries no organization column, so this check is the only guard
     * against a cross-organization link. The vulnerabilities are read through
     * {@link VulnerabilityQueryService#getEntitiesByIds}, and the missing IDs travel in the error values, so the
     * client can mark the wrong ones.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId organization of the request
     * @param vulnerabilityIds the vulnerability IDs
     * @return the vulnerabilities, by number; empty for no IDs
     * @throws ValidationException with {@link ExceptionDomainKazanError#VAL_COMPLIANCE_RISK_VULNERABILITY_NOT_FOUND}
     *         if an ID is no live vulnerability of the organization, naming the IDs
     */
    private List<Vulnerability> ensureVulnerabilitiesExist(UUID organizationId, Collection<UUID> vulnerabilityIds) {
        Set<UUID> wanted = new LinkedHashSet<>(vulnerabilityIds);
        List<Vulnerability> vulnerabilities = new ArrayList<>();
        // No IDs means the admin unlinked every vulnerability, so there is nothing to read.
        if (wanted.isEmpty()) {
            return vulnerabilities;
        }
        vulnerabilities = vulnerabilityQueryService.getEntitiesByIds(organizationId, wanted);
        // Every wanted ID was found, so the whole replace may go ahead.
        if (vulnerabilities.size() == wanted.size()) {
            return vulnerabilities;
        }

        // Goal: the refusal names exactly the IDs that are no live vulnerability of the organization, so the client
        // can fix its list. Every ID that was found is taken out of the wanted set; what stays is unknown.
        for (Vulnerability vulnerability : vulnerabilities) {
            // Remove the found ID, since it is not part of the refusal.
            wanted.remove(vulnerability.getId());
        }
        loggingService.error(LOG_PREFIX, LogLayer.HELPER,
                ComplianceRiskExceptionLogConstant.RISK_VULNERABILITIES_NOT_FOUND, wanted, organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_VULNERABILITY_NOT_FOUND,
                Map.of(ComplianceRiskConstant.FIELD_VULNERABILITY_IDS, new ArrayList<>(wanted)));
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
     * Removes the risk's links to requirements that are not wanted.
     *
     * Bigger picture:
     * First half of {@link #replaceRequirements}. The request holds the full set of every
     * framework, so any link outside it goes. The wanted links stay as they are, so their
     * join rows are not rewritten.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param risk the risk whose managed requirement set is changed in place
     * @param requirements the wanted requirements
     * @return how many links were removed
     */
    private int removeUnwantedRequirements(ComplianceRisk risk, List<ComplianceRequirement> requirements) {
        // 1. Collect the wanted IDs
        Set<UUID> wanted = new HashSet<>();
        // Goal: compare links by ID. We note the ID of every wanted requirement so a lookup is quick.
        for (ComplianceRequirement requirement : requirements) {
            wanted.add(requirement.getId());
        }

        // 2. Walk the current links and drop the unwanted ones
        int removed = 0;
        // Goal: after a save the risk is linked to exactly the requirements the admin ticked, in every framework.
        // We walk every requirement the risk is linked to now, with an iterator so we can remove while walking.
        Iterator<ComplianceRequirement> current = risk.getRequirements().iterator();
        while (current.hasNext()) {
            ComplianceRequirement linked = current.next();
            // A link the admin no longer ticked must go, so its controls stop treating the risk.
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
     * requirements. A
     * requirement already linked is matched by ID and not added again.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param risk the risk whose managed requirement set is changed in place
     * @param requirements the wanted requirements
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

package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceLinkReplacementInternal;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceFrameworkValidator;

/**
 * Purpose:
 * Resolves the requirement and asset IDs of a control update to entities and applies
 * them to the control's requirement and asset sets, each as its full new set.
 *
 * Bigger picture:
 * {@link ComplianceControlMapper#updateEntity} maps only the plain fields a client
 * owns and ignores the requirement links, because MapStruct cannot turn IDs into
 * managed requirements. This helper does that relational part for
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceControlServiceImpl#updateControl},
 * which resolves the IDs with {@link #resolveRequirements} before it changes anything,
 * then runs the mapper, makes one {@link #replaceRequirements} call and saves. The IDs
 * are the control's links over every framework, so links of any framework are added
 * and removed alike. The asset list is one {@link #replaceAssets} call, which resolves
 * the IDs through {@link ComplianceAssetValidator#ensureAssetsExist}. The managed sets
 * are changed in place, never replaced, so Hibernate writes only the join rows that
 * differ.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Component
@RequiredArgsConstructor
public class ComplianceControlMapperHelper {

    // Loads the requested requirements and refuses IDs that name no requirement.
    private final ComplianceFrameworkValidator frameworkValidator;

    // Resolves asset IDs to assets of the organization and refuses foreign ones.
    private final ComplianceAssetValidator assetValidator;

    /**
     * Purpose:
     * Resolves the requested requirement IDs to requirements.
     *
     * Bigger picture:
     * Duplicate IDs collapse into one, so a client that sends an ID twice links it
     * once. Every ID must name an existing requirement of any framework;
     * {@link ComplianceFrameworkValidator#ensureRequirementsExist} refuses the request
     * otherwise and names the unknown IDs. Runs before the control is changed, so a
     * refused request leaves the control as it was.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param control the control being linked, for its ID and organization in the log
     * @param requirementIds the requested requirement IDs, possibly with duplicates
     * @return the requirements, in no particular order; empty for no IDs
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException if an ID names no
     *         requirement
     */
    public List<ComplianceRequirement> resolveRequirements(ComplianceControl control, List<UUID> requirementIds) {
        // A LinkedHashSet collapses duplicate IDs and keeps the request's order for the error values.
        Set<UUID> wanted = new LinkedHashSet<>(requirementIds);
        return frameworkValidator.ensureRequirementsExist(wanted, control.getId(), control.getOrganizationId());
    }

    /**
     * Purpose:
     * Replaces the control's requirement links with the wanted ones.
     *
     * Bigger picture:
     * The one call {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceControlServiceImpl#updateControl}
     * makes for the links. It first removes the links that are not wanted
     * ({@link #removeUnwantedRequirements}) and then adds the wanted ones the control
     * lacks ({@link #addMissingRequirements}), so the control ends up with exactly the
     * wanted requirements, whatever their framework. An empty list unlinks all. Links
     * that stay are not touched, so their join rows are not rewritten.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param control the control whose managed requirement set is changed in place
     * @param requirements the wanted requirements, from {@link #resolveRequirements}
     * @return the linked requirements and how many links were added and removed, as a
     *         {@link ComplianceLinkReplacementInternal}
     */
    public ComplianceLinkReplacementInternal<ComplianceRequirement> replaceRequirements(
            ComplianceControl control, List<ComplianceRequirement> requirements) {
        // 1. Remove the links that are not wanted
        int removed = removeUnwantedRequirements(control, requirements);

        // 2. Add the wanted links the control does not have yet
        int added = addMissingRequirements(control, requirements);

        return new ComplianceLinkReplacementInternal<>(requirements, added, removed);
    }

    /**
     * Purpose:
     * Removes the control's links to requirements that are not wanted.
     *
     * Bigger picture:
     * First half of {@link #replaceRequirements}. The wanted links stay as they are,
     * so their join rows are not rewritten.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param control the control whose managed requirement set is changed in place
     * @param requirements the wanted requirements
     * @return how many links were removed
     */
    private int removeUnwantedRequirements(ComplianceControl control, List<ComplianceRequirement> requirements) {
        // 1. Collect the wanted IDs
        Set<UUID> wanted = requirementsTheAdminTicked(requirements);

        // 2. Walk the current links and drop the unwanted ones
        int removed = 0;
        // Goal: after a save the control serves exactly the requirements the admin ticked, in every framework.
        // We walk every requirement the control is linked to now, with an iterator so we can remove while walking.
        Iterator<ComplianceRequirement> current = control.getRequirements().iterator();
        while (current.hasNext()) {
            ComplianceRequirement linked = current.next();
            // A link the admin no longer ticked must go, so the requirement stops counting this control.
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
     * Adds the wanted requirements the control is not linked to yet.
     *
     * Bigger picture:
     * Second half of {@link #replaceRequirements}, run after
     * {@link #removeUnwantedRequirements}, so the control then holds exactly the
     * wanted requirements. A requirement already linked is matched by ID and not
     * added again.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param control the control whose managed requirement set is changed in place
     * @param requirements the wanted requirements
     * @return how many links were added
     */
    private int addMissingRequirements(ComplianceControl control, List<ComplianceRequirement> requirements) {
        // 1. Collect the IDs the control is linked to now
        Set<UUID> linked = new HashSet<>();
        // Goal: never link the same requirement twice. We note the ID of every requirement the control serves now.
        for (ComplianceRequirement requirement : control.getRequirements()) {
            linked.add(requirement.getId());
        }

        // 2. Add each wanted requirement that is not linked yet
        int added = 0;
        // Goal: the control serves every requirement the admin ticked. We walk the wanted requirements.
        for (ComplianceRequirement requirement : requirements) {
            // Only a requirement without a link yet is added; a kept link stays as it is, so its join row is not rewritten.
            if (!linked.contains(requirement.getId())) {
                control.getRequirements().add(requirement);
                linked.add(requirement.getId());
                added++;
            }
        }
        return added;
    }

    /**
     * Purpose:
     * Replaces the assets a control protects with the requested ones.
     *
     * Bigger picture:
     * The asset call {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceControlServiceImpl#updateControl}
     * makes for the asset list of a control edit. The IDs are resolved by
     * {@link ComplianceAssetValidator#ensureAssetsExist}, which collapses duplicates and
     * refuses the whole replace naming the IDs that are no asset of the organization, so
     * a control never protects another organization's asset. Then the unwanted links are
     * removed ({@link #removeUnwantedAssets}) and the missing ones added
     * ({@link #addMissingAssets}). The linked assets come back in number order.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request, which every asset must belong to
     * @param control the control whose managed asset set is changed in place
     * @param assetIds the requested asset IDs, possibly with duplicates
     * @return the linked assets and how many links were added and removed, as a
     *         {@link ComplianceLinkReplacementInternal}
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException if an ID is no asset of
     *         the organization
     */
    public ComplianceLinkReplacementInternal<ComplianceAsset> replaceAssets(UUID organizationId,
                                                                            ComplianceControl control,
                                                                            List<UUID> assetIds) {
        // 1. Resolve the requested assets in the organization
        List<ComplianceAsset> assets = assetValidator.ensureAssetsExist(organizationId, assetIds);

        // 2. Remove the links that are not wanted
        int removed = removeUnwantedAssets(control, assets);

        // 3. Add the wanted links the control does not have yet
        int added = addMissingAssets(control, assets);

        return new ComplianceLinkReplacementInternal<>(assets, added, removed);
    }

    /**
     * Purpose:
     * Removes the control's links to assets that are not wanted.
     *
     * Bigger picture:
     * First half of {@link #replaceAssets}. The wanted links stay as they are, so their
     * join rows are not rewritten.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param control the control whose managed asset set is changed in place
     * @param assets the wanted assets
     * @return how many links were removed
     */
    private int removeUnwantedAssets(ComplianceControl control, List<ComplianceAsset> assets) {
        // 1. Collect the wanted IDs
        Set<UUID> wanted = new HashSet<>();
        // Goal: compare links by ID. We note the ID of every wanted asset so a lookup is quick.
        for (ComplianceAsset asset : assets) {
            wanted.add(asset.getId());
        }

        // 2. Walk the current links and drop the unwanted ones
        int removed = 0;
        // Goal: after a save the control protects exactly the assets the admin picked.
        // We walk every asset the control is linked to now, with an iterator so we can remove while walking.
        Iterator<ComplianceAsset> current = control.getAssets().iterator();
        while (current.hasNext()) {
            ComplianceAsset linked = current.next();
            // An asset the admin no longer picked must go, so the control stops being listed as its protection.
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
     * Adds the wanted assets the control is not linked to yet.
     *
     * Bigger picture:
     * Second half of {@link #replaceAssets}, run after {@link #removeUnwantedAssets}, so
     * the control then protects exactly the wanted assets. An asset already linked is
     * matched by ID and not added again.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param control the control whose managed asset set is changed in place
     * @param assets the wanted assets
     * @return how many links were added
     */
    private int addMissingAssets(ComplianceControl control, List<ComplianceAsset> assets) {
        // 1. Collect the IDs the control is linked to now
        Set<UUID> linked = new HashSet<>();
        // Goal: never link the same asset twice. We note the ID of every asset the control protects now.
        for (ComplianceAsset asset : control.getAssets()) {
            linked.add(asset.getId());
        }

        // 2. Add each wanted asset that is not linked yet
        int added = 0;
        // Goal: the control protects every asset the admin picked. We walk the wanted assets in order.
        for (ComplianceAsset asset : assets) {
            // Only an asset without a link yet is added; a kept link stays as it is, so its join row is not rewritten.
            if (!linked.contains(asset.getId())) {
                control.getAssets().add(asset);
                linked.add(asset.getId());
                added++;
            }
        }
        return added;
    }

    /**
     * Purpose:
     * Notes which requirements the admin ticked, by ID.
     *
     * Bigger picture:
     * Links are compared by requirement ID, not by entity identity, because the
     * requirements of a request and those already linked can be separate instances.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param requirements the requirements
     * @return their IDs
     */
    private Set<UUID> requirementsTheAdminTicked(List<ComplianceRequirement> requirements) {
        Set<UUID> tickedRequirements = new HashSet<>();
        // Goal: compare links by ID. We note the ID of every given requirement so a lookup is quick.
        for (ComplianceRequirement requirement : requirements) {
            tickedRequirements.add(requirement.getId());
        }
        return tickedRequirements;
    }
}

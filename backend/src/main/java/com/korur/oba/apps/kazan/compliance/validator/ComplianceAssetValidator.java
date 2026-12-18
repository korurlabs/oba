package com.korur.oba.apps.kazan.compliance.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceAssetConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceAssetExceptionLogConstant;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetStatus;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceAssetInventoryRule;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceAssetRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.otak.relation.service.RelationQueryService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Checks asset lookups, the owner, the retirement rule and the delete rule of an asset of an organization.
 *
 * Bigger picture:
 * Holds the business rules of the asset inventory, so the asset, risk and control services ask one place and never
 * check an asset of another organization themselves. The join tables carry no organization column, so these checks are
 * the only guard against a cross-organization link. Of other domains it reads the organization members, through
 * {@link OrganizationMemberQueryService}, to check the owner, and Otak's relations, through
 * {@link RelationQueryService}, to check the supplier.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-19
 */
@Component
@RequiredArgsConstructor
public class ComplianceAssetValidator {

    // Prefix that tags every log line of this validator.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceAssetValidator.class);

    // Reads assets scoped by organization.
    private final ComplianceAssetRepository assetRepository;

    // Finds the risks that still link to an asset before its delete.
    private final ComplianceRiskRepository riskRepository;

    // Tells whether an asset belongs to the inventory, so only such an asset is linked.
    private final ComplianceAssetInventoryRule inventoryRule;

    // Reads the memberships of the organization, so the owner of an asset is an active member.
    private final OrganizationMemberQueryService organizationMemberQueryService;

    // Reads Otak's relations, so the supplier of an asset is a supplier of the organization.
    private final RelationQueryService relationQueryService;

    // Logs each refusal before it is thrown.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Ensures the organization has the asset and returns it. An asset of another organization is a missing one, so its
     * existence does not leak.
     *
     * Bigger picture:
     * Used by the asset reads and writes that name one asset. The lookup is scoped by organization, which is what keeps
     * one tenant from reading or changing another tenant's inventory.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId organization of the request
     * @param assetId ID of the asset
     * @return the asset
     * @throws NotFoundException if the organization has no asset with the ID
     */
    public ComplianceAsset ensureAssetExists(UUID organizationId, UUID assetId) {
        Optional<ComplianceAsset> asset = assetRepository.findByIdAndOrganizationId(assetId, organizationId);
        // Another organization's asset reads as missing, so its existence does not leak.
        if (asset.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, ComplianceAssetExceptionLogConstant.ASSET_NOT_FOUND,
                    assetId, organizationId);
            throw new NotFoundException(ExceptionDomainKazanError.NOT_COMPLIANCE_ASSET_FOUND,
                    Map.of(ComplianceAssetConstant.FIELD_ASSET_ID, assetId));
        }
        return asset.get();
    }

    /**
     * Purpose:
     * Ensures a client write of an asset is based on the version stored now.
     *
     * Bigger picture:
     * Two admins can open the same asset and save one after the other. Every client
     * write sends the version it read, from {@link ComplianceAsset#getVersion()}; when the stored
     * version differs, someone changed the asset since, and the write is refused with
     * 409 instead of overwriting that change unseen. The error values carry the
     * stored version, so the client can tell the user to reload. Imports and other
     * server-side writes do not call this check, since they read the asset in the same
     * transaction they write it in.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId organization of the request, for the log
     * @param asset the loaded asset
     * @param version the version the client sent; a body without it is refused with 422 before this check
     * @throws ConflictException with {@link ExceptionDomainKazanError#STA_COMPLIANCE_ASSET_VERSION_OUTDATED} if
     *         the version differs from the stored one
     */
    public void ensureVersion(UUID organizationId, ComplianceAsset asset, long version) {
        // Goal: no admin silently overwrites another admin's edit of the same asset.
        // A different number means someone saved the asset after this client read it, so we refuse with 409.
        if (version != asset.getVersion()) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, ComplianceAssetExceptionLogConstant.VERSION_OUTDATED,
                    asset.getId(), organizationId, version, asset.getVersion());
            Map<String, Object> errorValues = new HashMap<>();
            errorValues.put(ComplianceAssetConstant.FIELD_ASSET_ID, asset.getId().toString());
            errorValues.put(ComplianceAssetConstant.FIELD_VERSION, asset.getVersion());
            throw new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_ASSET_VERSION_OUTDATED, errorValues);
        }
    }

    /**
     * Purpose:
     * Ensures every ID is an asset of the organization's inventory and returns those assets by number. Duplicate IDs
     * count once. {@link ComplianceAssetInventoryRule} decides which asset is in the inventory: made by hand, or a
     * find reviewed as IN_SCOPE.
     *
     * Bigger picture:
     * Used before the assets of a risk or a control are replaced, so a link never points at an asset of another
     * organization, and never at a find that waits for review, is part of another asset or was ignored. Such a find
     * has no key, owner or C/I/A, so a risk on it could not be rated and an auditor could not find it in the
     * inventory. The wrong IDs travel in the error values, so the client can mark them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId organization of the request
     * @param assetIds the asset IDs
     * @return the assets, by number; empty for no IDs
     * @throws ValidationException if an ID is no asset of the organization, or an asset outside the inventory,
     *                             naming the IDs
     */
    public List<ComplianceAsset> ensureAssetsExist(UUID organizationId, Collection<UUID> assetIds) {
        Set<UUID> wanted = new LinkedHashSet<>(assetIds);
        List<ComplianceAsset> assets = new ArrayList<>();
        // No IDs means no links to check, so the query is skipped.
        if (wanted.isEmpty()) {
            return assets;
        }
        assets = assetRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId, wanted);

        // Fewer rows than IDs: some ID is no asset of this organization, which must never be linked.
        if (assets.size() != wanted.size()) {
            // Goal: the refusal names exactly the IDs that are no asset of the organization.
            // Every found ID leaves the wanted set.
            for (ComplianceAsset asset : assets) {
                // What stays in the wanted set after the loop is unknown to the organization.
                wanted.remove(asset.getId());
            }
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, ComplianceAssetExceptionLogConstant.ASSETS_NOT_FOUND,
                    wanted, organizationId);
            throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_NOT_FOUND,
                    Map.of(ComplianceAssetConstant.FIELD_ASSET_IDS, new ArrayList<>(wanted)));
        }

        List<UUID> unkeyed = new ArrayList<>();
        // Goal: collect the finds outside the inventory, since a risk or control on them could not be rated or
        // audited.
        for (ComplianceAsset asset : assets) {
            // A find that waits for review, is part of another asset or was ignored is named in the refusal.
            if (!inventoryRule.isInTheInventory(asset)) {
                unkeyed.add(asset.getId());
            }
        }

        // Every asset is in the inventory, so the links may be written.
        if (unkeyed.isEmpty()) {
            return assets;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, ComplianceAssetExceptionLogConstant.ASSETS_NOT_KEYED,
                unkeyed, organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_NOT_KEYED,
                Map.of(ComplianceAssetConstant.FIELD_ASSET_IDS, unkeyed));
    }

    /**
     * Purpose:
     * Ensures the owner an asset write names is a person who is an active member of the organization.
     *
     * Bigger picture:
     * ISO/IEC 27001 A.5.9 asks that every asset of the inventory has an owner who is accountable for its protection,
     * which only a person who is a member of the organization can be, so an agent never owns an asset. A disabled
     * membership counts as none, and an unknown user reads the same as a member of another organization, so the
     * answer reveals nothing outside the tenant. A create, an update and an IN_SCOPE review that names an owner all
     * check it, so an asset whose owner left is saved again only with a new owner.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @param organizationId the organization of the request
     * @param ownerId the user id of the owner
     * @throws ValidationException with {@link ExceptionDomainKazanError#VAL_COMPLIANCE_ASSET_OWNER_NOT_MEMBER} if
     *         the owner is no active member of the organization or is an agent
     */
    public void ensureOwnerIsMember(UUID organizationId, UUID ownerId) {
        // A person who is an active member of the organization may own its assets.
        if (isPersonActiveMember(organizationId, ownerId)) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, ComplianceAssetExceptionLogConstant.OWNER_NOT_MEMBER,
                ownerId, organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_OWNER_NOT_MEMBER,
                Map.of(ComplianceAssetConstant.FIELD_OWNER_ID, ownerId.toString()));
    }

    /**
     * Purpose:
     * Ensures the supplier an asset write names is a SUPPLIER relation of the organization in Otak; no supplier passes.
     *
     * Bigger picture:
     * ISO/IEC 27001 A.5.19 to A.5.22 ask which supplier provides each service, and Otak holds the suppliers, so an asset
     * names one of them rather than a free text. An unknown id, a relation of another organization, a lead and a
     * customer all read as no supplier, so the answer reveals nothing outside the tenant. A relation's type can change
     * after it was linked, so a create and an update both check it, and an asset whose supplier became a customer is
     * saved again only with another supplier or none.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param organizationId the organization of the request
     * @param supplierId the relation id of the supplier, or null when the asset has none
     * @throws ValidationException with {@link ExceptionDomainKazanError#VAL_COMPLIANCE_ASSET_SUPPLIER_NOT_SUPPLIER} if
     *         the relation is no supplier of the organization
     */
    public void ensureSupplierIsSupplier(UUID organizationId, UUID supplierId) {
        // An asset without a supplier needs no check.
        if (supplierId == null) {
            return;
        }
        // A supplier relation of this organization may provide its assets.
        if (relationQueryService.isSupplier(organizationId, supplierId)) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, ComplianceAssetExceptionLogConstant.SUPPLIER_NOT_SUPPLIER,
                supplierId, organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_SUPPLIER_NOT_SUPPLIER,
                Map.of(ComplianceAssetConstant.FIELD_SUPPLIER_ID, supplierId.toString()));
    }

    /**
     * Purpose:
     * Ensures a retired asset has a retirement reason and an active asset none, the rule the database check also
     * enforces.
     *
     * Bigger picture:
     * Checked before an asset is saved, so the client gets a 422 with the status instead of a database error. A retired
     * asset keeps its history in the risk register, and the reason tells an auditor why it left the scope.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param status the status the asset will have
     * @param retirementReason the stripped reason, null when none or blank
     * @throws ValidationException if the reason does not match the status
     */
    public void validateRetirement(ComplianceAssetStatus status, String retirementReason) {
        boolean retired = status == ComplianceAssetStatus.RETIRED;
        boolean reasonGiven = retirementReason != null;
        // A retired asset with a reason, or a live asset without one, is consistent.
        if (retired == reasonGiven) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                ComplianceAssetExceptionLogConstant.ASSET_RETIREMENT_INCONSISTENT, status, reasonGiven);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_RETIREMENT_INCONSISTENT,
                Map.of(ComplianceAssetConstant.FIELD_STATUS, status));
    }

    /**
     * Purpose:
     * Ensures the asset may be deleted: it was made by hand, and no risk of its organization links to it, since a
     * risk needs an asset. An asset still in use as a risk scenario can be retired instead. Other delete rules join
     * here, so the asset service has one place to ask.
     *
     * Bigger picture:
     * Called by the asset delete before anything is removed. Every risk scenario needs at least one asset, so deleting
     * the last asset of a risk would leave the register with a scenario on nothing. A discovered asset would come back
     * with the next sync, so it is reviewed as IGNORED instead of deleted.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param asset the asset to delete
     * @throws ConflictException if the asset was discovered, or if risks link to it,
     *                           naming their keys
     */
    public void ensureDeletable(ComplianceAsset asset) {
        // A discovered asset would come back with the next sync, so it is reviewed as IGNORED instead of deleted.
        if (asset.getSource() != ComplianceAssetSource.MANUAL) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, ComplianceAssetExceptionLogConstant.ASSET_DISCOVERED,
                    asset.getId(), asset.getOrganizationId(), asset.getSource());
            throw new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_ASSET_DISCOVERED);
        }
        List<ComplianceRisk> risks = riskRepository.findByOrganizationIdAndAssets_Id(asset.getOrganizationId(),
                asset.getId());
        // No risk names the asset, so it can go.
        if (risks.isEmpty()) {
            return;
        }
        List<String> riskKeys = new ArrayList<>();
        // Goal: the refusal names the risks that still name the asset, so the admin knows what to change first.
        for (ComplianceRisk risk : risks) {
            riskKeys.add(risk.getKey());
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, ComplianceAssetExceptionLogConstant.ASSET_HAS_RISKS,
                asset.getId(), asset.getOrganizationId(), riskKeys);
        throw new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_ASSET_HAS_RISKS,
                Map.of(ComplianceAssetConstant.FIELD_RISK_KEYS, riskKeys));
    }

    /**
     * Purpose:
     * Ensures no live backup source is read through the asset, so the asset may be deleted.
     *
     * Bigger picture:
     * A backup source reads its Azure resource through its asset, and its runs prove that asset's backup, so the
     * asset stays while a source uses it; the admin removes the sources or retires the asset instead. The asset
     * service reads the names through the backup domain and passes them in, so this validator stays free of the
     * backup domain. It runs before {@link #ensureDeletable}, whose answer for a discovered asset would point the
     * admin at a review instead of the backup sources.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param asset       the asset to delete
     * @param sourceNames the names of the live backup sources read through the asset
     * @throws ConflictException if a source uses the asset, naming the sources
     */
    public void ensureNoLiveBackupSource(ComplianceAsset asset, List<String> sourceNames) {
        // No backup source reads the asset, so this rule does not stop the delete.
        if (sourceNames.isEmpty()) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, ComplianceAssetExceptionLogConstant.ASSET_HAS_BACKUP_SOURCES,
                asset.getId(), asset.getOrganizationId(), sourceNames);
        throw new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_ASSET_HAS_BACKUP_SOURCES,
                Map.of(ComplianceAssetConstant.FIELD_BACKUP_SOURCE_NAMES, sourceNames));
    }

    /**
     * Purpose:
     * Answers whether a user is a person, not an agent, with an active membership in the organization.
     *
     * Bigger picture:
     * The owner of an asset answers for its protection, so a missing or disabled membership counts as none and an
     * agent never qualifies.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @param organizationId the organization of the request
     * @param userId the user
     * @return true when the user is a person with an active membership in the organization
     */
    private boolean isPersonActiveMember(UUID organizationId, UUID userId) {
        Optional<OrganizationMember> membership = organizationMemberQueryService.findMember(organizationId, userId);
        // A missing or disabled membership makes the user no member.
        if (membership.isEmpty() || membership.get().getStatus() != OrganizationMemberStatus.ACTIVE) {
            return false;
        }
        // An agent is a member but never answers for an asset.
        return !AgentValidator.isAgent(membership.get().getUser());
    }
}

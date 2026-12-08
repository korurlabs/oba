package com.korur.oba.apps.kazan.compliance.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRequirementControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceApplicability;
import com.korur.oba.apps.kazan.compliance.service.impl.ComplianceRequirementQueryServiceImpl;

/**
 * Purpose:
 * Holds the organization's applicability rows and control links of a set of
 * requirements, each keyed by requirement ID.
 *
 * Bigger picture:
 * Loaded once per list by {@link ComplianceRequirementQueryServiceImpl}, so building the
 * Statement of Applicability rows runs no query per requirement.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 * @param applicabilities the organization's applicability row per requirement ID
 * @param links           the organization's control links per requirement ID
 */
public record ComplianceRequirementApplicabilityAndLinksInternal(
        Map<UUID, ComplianceApplicability> applicabilities,
        Map<UUID, List<ComplianceRequirementControlLinkProjection>> links
) {

    /**
     * Purpose:
     * Returns the organization's applicability row of one requirement.
     *
     * Bigger picture:
     * A requirement without a row applies, which the caller decides from null; no row
     * means the organization never changed the default.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param requirementId the requirement
     * @return the row, or null when the organization never decided
     */
    public ComplianceApplicability applicabilityOf(UUID requirementId) {
        return applicabilities.get(requirementId);
    }

    /**
     * Purpose:
     * Returns the organization's control links of one requirement.
     *
     * Bigger picture:
     * An unlinked requirement gets an empty list, so callers never check for null.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param requirementId the requirement
     * @return the links in control number order, empty when none
     */
    public List<ComplianceRequirementControlLinkProjection> linksOf(UUID requirementId) {
        List<ComplianceRequirementControlLinkProjection> requirementLinks = links.get(requirementId);
        // No control of the organization covers this requirement yet (a gap). An empty list lets the status say so.
        if (requirementLinks == null) {
            return List.of();
        }
        return requirementLinks;
    }
}

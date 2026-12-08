package com.korur.oba.apps.kazan.compliance.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceControlMapperHelper;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceEvidenceMapperHelper;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceRiskMapperHelper;

/**
 * Purpose:
 * Holds the outcome of one replace of a link set: the entities linked from now on and
 * how many links the replace added and removed.
 *
 * Bigger picture:
 * Returned by the public replace methods of {@link ComplianceRiskMapperHelper},
 * {@link ComplianceControlMapperHelper#replaceRequirements},
 * {@link ComplianceControlMapperHelper#replaceAssets} and
 * {@link ComplianceEvidenceMapperHelper}, so a service makes one call for the whole
 * replace and still has what it logs for the audit trail and, where it answers with
 * them, the linked entities in the order their validator returned them. Both counts
 * are 0 when the request named exactly the links the entity already had.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 * @param linked the entities the request names, resolved and checked against the organization, without duplicates
 * @param added how many links the replace created
 * @param removed how many links the replace dropped
 * @param <T> the kind of linked entity, such as an asset or a control
 */
public record ComplianceLinkReplacementInternal<T>(

        // The wanted entities of the link set, in the order their validator returned them.
        List<T> linked,

        // Links the replace created, one per wanted entity that was not linked yet.
        int added,

        // Links the replace dropped, one per linked entity that is no longer wanted.
        int removed
) {
}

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
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceLinkSetReplacer;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceEvidenceValidator;

/**
 * Purpose:
 * Resolves the control IDs of an evidence update to controls and applies them to the
 * evidence's control set.
 *
 * Bigger picture:
 * {@link ComplianceEvidenceMapper} maps only the fields a client owns and ignores the
 * control links, which an evidence update replaces as a full set from the same body.
 * This helper does the relational part for
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceEvidenceServiceImpl#updateEvidence},
 * so the service makes one call. The IDs are checked against the organization by
 * {@link ComplianceEvidenceValidator#ensureControlsExist}, which refuses the whole
 * replace when one ID is foreign, so evidence never proves another organization's
 * control. The managed set is changed in place, never replaced, so Hibernate writes
 * only the join rows that differ.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
@Component
@RequiredArgsConstructor
public class ComplianceEvidenceMapperHelper {

    // Resolves control IDs to controls of the organization and refuses foreign ones.
    private final ComplianceEvidenceValidator evidenceValidator;

    // Makes a link set hold exactly the wanted entities and counts the links added and removed.
    private final ComplianceLinkSetReplacer linkSetReplacer;

    /**
     * Purpose:
     * Replaces the controls an evidence item proves with the requested ones.
     *
     * Bigger picture:
     * The control call of an evidence update. The IDs are resolved by
     * {@link ComplianceEvidenceValidator#ensureControlsExist}, which collapses duplicates
     * and refuses the whole replace naming the IDs that are no control of the
     * organization. Then the unwanted links are removed through {@link ComplianceLinkSetReplacer#replace}
     * and the missing ones added, so the evidence ends up
     * proving exactly the requested controls.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request, which every control must belong to
     * @param evidence the evidence whose managed control set is changed in place
     * @param controlIds the requested control IDs, possibly with duplicates
     * @return the linked controls and how many links were added and removed, as a
     *         {@link ComplianceLinkReplacementInternal}
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException if an ID is no control of
     *         the organization
     */
    public ComplianceLinkReplacementInternal<ComplianceControl> replaceControls(UUID organizationId,
                                                                        ComplianceEvidence evidence,
                                                                        List<UUID> controlIds) {
        // Resolve the requested controls in the organization;
        // duplicates collapse and an unknown ID refuses the whole replace.
        List<ComplianceControl> controls = evidenceValidator.ensureControlsExist(organizationId, controlIds);
        // Make the evidence's controls exactly the wanted ones;
        // a kept link stays untouched, so its join row is not rewritten.
        return linkSetReplacer.replace(evidence.getControls(), controls, ComplianceControl::getId);
    }
}

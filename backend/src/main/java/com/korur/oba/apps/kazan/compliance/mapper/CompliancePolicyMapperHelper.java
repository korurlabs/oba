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
import com.korur.oba.apps.kazan.compliance.entity.CompliancePolicy;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceLinkSetReplacer;
import com.korur.oba.apps.kazan.compliance.validator.CompliancePolicyValidator;

/**
 * Purpose:
 * Resolves the control IDs of a policy write to controls and applies them to the
 * policy's control links.
 *
 * Bigger picture:
 * {@link CompliancePolicyMapper} maps only the fields a client owns and ignores the
 * controls, which a policy create sets and a policy update replaces as a full set from
 * the same body. The IDs are resolved by {@link CompliancePolicyValidator#ensureControlsExist},
 * which refuses the whole replace when one ID is no control of the organization, so a
 * policy never backs another organization's control. The managed set is changed in
 * place, never replaced, so Hibernate writes only the join rows that differ.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Component
@RequiredArgsConstructor
public class CompliancePolicyMapperHelper {

    // Resolves control IDs to controls of the organization and refuses foreign ones.
    private final CompliancePolicyValidator policyValidator;

    // Makes a link set hold exactly the wanted entities and counts the links added and removed.
    private final ComplianceLinkSetReplacer linkSetReplacer;

    /**
     * Purpose:
     * Replaces the controls a policy backs with the requested ones.
     *
     * Bigger picture:
     * The control call of a policy create and of a policy update. Duplicates collapse, an
     * empty list unlinks every control, and an unknown ID refuses the whole replace
     * before any link changes.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request, which every control must belong to
     * @param policy the policy whose managed control set is changed in place; may be new and unsaved
     * @param controlIds the requested control IDs, possibly with duplicates
     * @return the linked controls and how many links were added and removed, as a
     *         {@link ComplianceLinkReplacementInternal}
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException if an ID is no control of
     *         the organization
     */
    public ComplianceLinkReplacementInternal<ComplianceControl> replaceControls(UUID organizationId,
                                                                                CompliancePolicy policy,
                                                                                List<UUID> controlIds) {
        // Resolve the requested controls in the organization;
        // duplicates collapse and an unknown ID refuses the whole replace.
        List<ComplianceControl> controls = policyValidator.ensureControlsExist(organizationId, controlIds);
        // Make the policy's controls exactly the wanted ones;
        // a kept link stays untouched, so its join row is not rewritten.
        return linkSetReplacer.replace(policy.getControls(), controls, ComplianceControl::getId);
    }
}

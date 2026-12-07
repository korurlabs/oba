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
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceLinkReplacementInternal;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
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
 * @updated 2026-12-06
 */
@Component
@RequiredArgsConstructor
public class ComplianceEvidenceMapperHelper {

    // Resolves control IDs to controls of the organization and refuses foreign ones.
    private final ComplianceEvidenceValidator evidenceValidator;

    /**
     * Purpose:
     * Replaces the controls an evidence item proves with the requested ones.
     *
     * Bigger picture:
     * The control call of an evidence update. The IDs are resolved by
     * {@link ComplianceEvidenceValidator#ensureControlsExist}, which collapses duplicates
     * and refuses the whole replace naming the IDs that are no control of the
     * organization. Then the unwanted links are removed ({@link #removeUnwantedControls})
     * and the missing ones added ({@link #addMissingControls}), so the evidence ends up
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
        // 1. Resolve the requested controls in the organization
        List<ComplianceControl> controls = evidenceValidator.ensureControlsExist(organizationId, controlIds);

        // 2. Remove the links that are not wanted
        int removed = removeUnwantedControls(evidence, controls);

        // 3. Add the wanted links the evidence does not have yet
        int added = addMissingControls(evidence, controls);

        return new ComplianceLinkReplacementInternal<>(controls, added, removed);
    }

    /**
     * Purpose:
     * Removes the evidence's links to controls that are not wanted.
     *
     * Bigger picture:
     * First half of {@link #replaceControls}. The wanted links stay as they are, so
     * their join rows are not rewritten.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param evidence the evidence whose managed control set is changed in place
     * @param controls the wanted controls
     * @return how many links were removed
     */
    private int removeUnwantedControls(ComplianceEvidence evidence, List<ComplianceControl> controls) {
        // 1. Collect the wanted IDs
        Set<UUID> wanted = new HashSet<>();
        // Goal: compare links by ID. We note the ID of every wanted control so a lookup is quick.
        for (ComplianceControl control : controls) {
            wanted.add(control.getId());
        }

        // 2. Walk the current links and drop the unwanted ones
        int removed = 0;
        // Goal: after a save the evidence proves exactly the controls the admin picked.
        // We walk every control the evidence is linked to now, with an iterator so we can remove while walking.
        Iterator<ComplianceControl> current = evidence.getControls().iterator();
        while (current.hasNext()) {
            ComplianceControl linked = current.next();
            // A control the admin no longer picked must go, so the evidence stops counting as its proof.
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
     * Adds the wanted controls the evidence is not linked to yet.
     *
     * Bigger picture:
     * Second half of {@link #replaceControls}, run after {@link #removeUnwantedControls},
     * so the evidence then proves exactly the wanted controls. A control already linked
     * is matched by ID and not added again.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param evidence the evidence whose managed control set is changed in place
     * @param controls the wanted controls
     * @return how many links were added
     */
    private int addMissingControls(ComplianceEvidence evidence, List<ComplianceControl> controls) {
        // 1. Collect the IDs the evidence is linked to now
        Set<UUID> linked = new HashSet<>();
        // Goal: never link the same control twice. We note the ID of every control the evidence proves now.
        for (ComplianceControl control : evidence.getControls()) {
            linked.add(control.getId());
        }

        // 2. Add each wanted control that is not linked yet
        int added = 0;
        // Goal: the evidence proves every control the admin picked. We walk the wanted controls in order.
        for (ComplianceControl control : controls) {
            // Only a control without a link yet is added; a kept link stays as it is, so its join row is not rewritten.
            if (!linked.contains(control.getId())) {
                evidence.getControls().add(control);
                linked.add(control.getId());
                added++;
            }
        }
        return added;
    }
}

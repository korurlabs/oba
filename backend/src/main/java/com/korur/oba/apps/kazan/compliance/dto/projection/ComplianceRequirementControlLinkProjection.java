package com.korur.oba.apps.kazan.compliance.dto.projection;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;

/**
 * Purpose:
 * Carries one link of a control of an organization to a requirement, with the key,
 * name and outcome of the control, as a requirement row shows it.
 *
 * Bigger picture:
 * Filled by one query for all requirements of a list, so the requirement rows and
 * their derived status are built without a query per row.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public interface ComplianceRequirementControlLinkProjection {

    /**
     * Purpose:
     * Returns the requirement the link points to.
     *
     * Bigger picture:
     * Groups the links of one query by requirement.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the requirement ID
     */
    UUID getRequirementId();

    /**
     * Purpose:
     * Returns the linked control.
     *
     * Bigger picture:
     * Lets a requirement row link to the control it is served by.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the control ID
     */
    UUID getControlId();

    /**
     * Purpose:
     * Returns the key of the linked control, such as KCTL-23.
     *
     * Bigger picture:
     * Shown in the requirement row so members recognise the control.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the control key
     */
    String getControlKey();

    /**
     * Purpose:
     * Returns the name of the linked control.
     *
     * Bigger picture:
     * Shown next to the key in the requirement row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the control name
     */
    String getControlName();

    /**
     * Purpose:
     * Returns the outcome of the linked control.
     *
     * Bigger picture:
     * Input to the derived status of the requirement.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the control outcome
     */
    ComplianceControlOutcome getOutcome();
}

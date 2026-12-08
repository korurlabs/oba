package com.korur.oba.apps.kazan.compliance.dto.projection;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;

/**
 * Purpose:
 * Carries one link of an asset or an evidence item to a control of the organization,
 * with the key, name and current outcome of the control. The owner is the linked
 * asset or evidence item.
 *
 * Bigger picture:
 * Filled by one query for all rows of a list, so asset and evidence rows show their
 * controls without a query per row.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public interface ComplianceControlLinkProjection {

    /**
     * Purpose:
     * Returns the asset or evidence item that holds the link.
     *
     * Bigger picture:
     * Groups the links of one query by their owner.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the owner ID
     */
    UUID getOwnerId();

    /**
     * Purpose:
     * Returns the linked control.
     *
     * Bigger picture:
     * Lets a row link to the control it is served by.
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
     * Shown in the row so members recognise the control.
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
     * Shown next to the key in the row.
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
     * Returns the current outcome of the linked control.
     *
     * Bigger picture:
     * Shows at a glance whether the control behind an asset or evidence item works.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the control outcome
     */
    ComplianceControlOutcome getOutcome();
}

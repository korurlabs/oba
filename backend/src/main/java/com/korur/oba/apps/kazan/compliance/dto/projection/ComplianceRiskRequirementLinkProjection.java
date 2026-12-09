package com.korur.oba.apps.kazan.compliance.dto.projection;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal


/**
 * Purpose:
 * Carries one requirement met by a control of a risk, with the key, code and title of
 * the requirement.
 *
 * Bigger picture:
 * Filled by one query for all rows of a risk list, so a risk row shows the
 * requirements its controls meet without a query per row. A risk stores no
 * requirements of its own, so these rows are its only source.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-09
 */
public interface ComplianceRiskRequirementLinkProjection {

    /**
     * Purpose:
     * Returns the risk that holds the link.
     *
     * Bigger picture:
     * Groups the links of one query by risk.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the risk ID
     */
    UUID getRiskId();

    /**
     * Purpose:
     * Returns the linked requirement.
     *
     * Bigger picture:
     * Lets a risk row link to the requirement and show it once per risk.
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
     * Returns the key of the linked requirement.
     *
     * Bigger picture:
     * Identifies the requirement across frameworks.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the requirement key
     */
    String getRequirementKey();

    /**
     * Purpose:
     * Returns the code of the linked requirement, such as A.5.1.
     *
     * Bigger picture:
     * Shown in the risk row as the framework's own reference.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the requirement code
     */
    String getCode();

    /**
     * Purpose:
     * Returns the title of the linked requirement.
     *
     * Bigger picture:
     * Shown next to the code in the risk row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the requirement title
     */
    String getTitle();
}

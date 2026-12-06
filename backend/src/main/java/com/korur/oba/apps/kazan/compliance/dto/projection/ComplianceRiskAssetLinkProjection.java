package com.korur.oba.apps.kazan.compliance.dto.projection;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;

/**
 * Purpose:
 * Carries one link of a risk to an asset of the organization, with the key, title and
 * score of the risk and the key, name and classification of the asset, so either side
 * can show the other. The score is likelihood times impact.
 *
 * Bigger picture:
 * Filled by one query for all rows of a risk list or an asset list, so both registers
 * show their links without a query per row.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public interface ComplianceRiskAssetLinkProjection {

    /**
     * Purpose:
     * Returns the linked risk.
     *
     * Bigger picture:
     * Groups the links by risk when risk rows are built.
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
     * Returns the key of the linked risk, such as KRSK-04.
     *
     * Bigger picture:
     * Shown in an asset row so members recognise the risk.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the risk key
     */
    String getRiskKey();

    /**
     * Purpose:
     * Returns the title of the linked risk.
     *
     * Bigger picture:
     * Shown next to the key in an asset row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the risk title
     */
    String getRiskTitle();

    /**
     * Purpose:
     * Returns the score of the linked risk, likelihood times impact.
     *
     * Bigger picture:
     * Lets an asset row show how serious the risks on it are.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the risk score
     */
    int getRiskScore();

    /**
     * Purpose:
     * Returns the linked asset.
     *
     * Bigger picture:
     * Groups the links by asset when asset rows are built.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the asset ID
     */
    UUID getAssetId();

    /**
     * Purpose:
     * Returns the key of the linked asset, such as KAST-07.
     *
     * Bigger picture:
     * Shown in a risk row so members recognise the asset.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the asset key
     */
    String getAssetKey();

    /**
     * Purpose:
     * Returns the name of the linked asset.
     *
     * Bigger picture:
     * Shown next to the key in a risk row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the asset name
     */
    String getAssetName();

    /**
     * Purpose:
     * Returns the confidentiality rating of the linked asset.
     *
     * Bigger picture:
     * One of the three ratings a risk row derives the asset's criticality from.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the confidentiality level
     */
    ComplianceAssetLevel getConfidentiality();

    /**
     * Purpose:
     * Returns the integrity rating of the linked asset.
     *
     * Bigger picture:
     * One of the three ratings a risk row derives the asset's criticality from.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the integrity level
     */
    ComplianceAssetLevel getIntegrity();

    /**
     * Purpose:
     * Returns the availability rating of the linked asset.
     *
     * Bigger picture:
     * One of the three ratings a risk row derives the asset's criticality from.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the availability level
     */
    ComplianceAssetLevel getAvailability();
}

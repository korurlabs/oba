package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Purpose:
 * Names the theme a requirement belongs to within its framework, such as the four
 * themes of the ISO/IEC 27001:2022 Annex A controls.
 *
 * Bigger picture:
 * Stored on {@link com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement}
 * and offered as a filter of the requirement list, so a Statement of Applicability
 * can be read theme by theme. Null for a framework whose requirements have no themes.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public enum ComplianceRequirementTheme {

    // Annex A.5, the organizational controls.
    ORGANIZATIONAL,

    // Annex A.6, the people controls.
    PEOPLE,

    // Annex A.7, the physical controls.
    PHYSICAL,

    // Annex A.8, the technological controls.
    TECHNOLOGICAL
}

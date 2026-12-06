package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Purpose:
 * Holds how many requirement links one replace added to a control and how many it removed.
 *
 * Bigger picture:
 * Returned by {@link ComplianceControlMapperHelper#replaceRequirements}, so the service
 * makes one call for the whole replace and still logs both counts for the audit trail.
 * Both are 0 when the request named exactly the links the control already had.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 * @param added how many links to requirements of the framework were added
 * @param removed how many links to requirements of the framework were removed
 */
public record ComplianceRequirementLinkChange(

        // Links the replace created, one per wanted requirement that was not linked yet.
        int added,

        // Links the replace dropped, one per linked requirement of the framework that is no longer wanted.
        int removed
) {
}

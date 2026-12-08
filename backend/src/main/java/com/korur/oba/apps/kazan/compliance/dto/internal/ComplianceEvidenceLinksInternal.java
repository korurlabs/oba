package com.korur.oba.apps.kazan.compliance.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.entity.BackupRun;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.service.impl.ComplianceEvidenceQueryServiceImpl;
import com.korur.oba.apps.kazan.pullrequest.entity.PullRequestShare;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Holds the control links, users and sources of a set of evidence items.
 *
 * Bigger picture:
 * Read once by {@link ComplianceEvidenceQueryServiceImpl} for a list or a detail, so a
 * row and a detail always show the same controls, users and source display fields.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-07
 * @updated 2026-12-07
 * @param controls the control links per evidence ID, by control number
 * @param users    the collectors and last editors by user ID
 * @param shares   the cited pull request shares by ID
 * @param tickets  the cited tickets by ID
 * @param runs     the cited backup runs by ID
 */
public record ComplianceEvidenceLinksInternal(

        // The controls each item proves, per evidence ID, by control number.
        Map<UUID, List<ComplianceControlLinkProjection>> controls,

        // The collectors and last editors of the items, by user ID.
        Map<UUID, User> users,

        // The pull request shares the items cite, by ID.
        Map<UUID, PullRequestShare> shares,

        // The tickets the items cite, by ID.
        Map<UUID, Ticket> tickets,

        // The backup runs the items cite, by ID.
        Map<UUID, BackupRun> runs
) {
}

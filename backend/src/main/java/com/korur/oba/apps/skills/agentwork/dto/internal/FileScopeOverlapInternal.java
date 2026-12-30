package com.korur.oba.apps.skills.agentwork.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.helper.FileScopeOverlap;

/**
 * Another ticket that builds on files an approved plan names, as {@link FileScopeOverlap#findOverlap}
 * finds it, so the plan's build waits for that ticket.
 *
 * @param ticketId the ticket that builds
 * @param paths    the entries of the approved plan it shares
 */
public record FileScopeOverlapInternal(UUID ticketId, List<String> paths) {
}

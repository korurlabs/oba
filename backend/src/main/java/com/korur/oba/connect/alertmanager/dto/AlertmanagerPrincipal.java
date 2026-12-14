package com.korur.oba.connect.alertmanager.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.alertmanager.enums.AlertmanagerSender;

/**
 * The caller of the Alertmanager webhook: an Alertmanager whose bearer token
 * matched. The organization is the one configured with that token, so a
 * notification never chooses the organization its alerts land in.
 *
 * @param organizationId the organization bound to the matched token
 * @param sender         which configured token matched
 * @param pinnedSystem   the system every alert of this caller is filed under,
 *                       replacing its own system label; null for the in-cluster
 *                       Alertmanager, whose labels choose the board
 */
public record AlertmanagerPrincipal(UUID organizationId, AlertmanagerSender sender, String pinnedSystem) {
}

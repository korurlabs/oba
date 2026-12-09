package com.korur.oba.apps.kazan.alertroute.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * Where an alert of one system goes: the board that receives its incident ticket and the playbook that ticket is
 * worked by.
 *
 * Bigger picture:
 * Read once per notification from the alert map by the Alertmanager handler and by oba's own incident reporter,
 * so routing an alert and naming its playbook adds no query per alert.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
 * @param boardId    the board that receives the incident ticket
 * @param playbookId the playbook the incident ticket is worked by, or null when the route names none
 */
public record AlertRouteTarget(UUID boardId, UUID playbookId) {
}

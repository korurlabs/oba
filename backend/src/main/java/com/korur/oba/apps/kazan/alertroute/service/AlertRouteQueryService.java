package com.korur.oba.apps.kazan.alertroute.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.alertroute.dto.internal.AlertRouteTarget;
import com.korur.oba.apps.kazan.alertroute.dto.response.AlertRouteResponse;

/**
 * Read service interface for an organization's alert map: which board of the
 * organization receives the incidents of each system.
 */
public interface AlertRouteQueryService {

    /**
     * Lists the organization's alert routes, sorted by system key.
     *
     * @param organizationId the organization that owns the routes
     * @return the organization's alert routes in system key order
     */
    List<AlertRouteResponse> listAlertRoutes(UUID organizationId);

    /**
     * Returns where the alerts of every mapped system of one organization go, the
     * board and the playbook, keyed by system key. Performs no access check: it
     * serves the Alertmanager webhook, which has no user and whose organization is
     * bound to its token.
     *
     * @param organizationId the organization that owns the routes
     * @return the board and playbook per system key; empty when the organization has no route
     */
    Map<String, AlertRouteTarget> getRoutesBySystem(UUID organizationId);

    /**
     * Returns where the alerts of systems without a route go: the board and the
     * playbook of the organization's default route. Performs no access check, as
     * {@link #getRoutesBySystem}.
     *
     * @param organizationId the organization that owns the routes
     * @return the default route's board and playbook, or empty when no route of the organization is the default
     */
    Optional<AlertRouteTarget> getDefaultRoute(UUID organizationId);

    /**
     * Lists the system keys of the organization's alert routes that name a
     * playbook, so the playbook domain can refuse to delete a playbook a route still
     * attaches to the incidents it opens.
     *
     * @param organizationId the organization that owns the routes
     * @param playbookId     the playbook
     * @return the system keys in alphabetical order; empty when no route names the playbook
     */
    List<String> listSystemKeysByPlaybookId(UUID organizationId, UUID playbookId);
}

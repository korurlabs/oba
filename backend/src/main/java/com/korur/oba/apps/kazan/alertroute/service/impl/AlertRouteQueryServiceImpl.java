package com.korur.oba.apps.kazan.alertroute.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.alertroute.dto.internal.AlertRouteTarget;
import com.korur.oba.apps.kazan.alertroute.dto.projection.AlertRouteBoardProjection;
import com.korur.oba.apps.kazan.alertroute.dto.response.AlertRouteResponse;
import com.korur.oba.apps.kazan.alertroute.mapper.AlertRouteMapper;
import com.korur.oba.apps.kazan.alertroute.repository.AlertRouteRepository;
import com.korur.oba.apps.kazan.alertroute.service.AlertRouteQueryService;

/**
 * Implementation of alert map read operations.
 *
 * All methods run within a read-only transaction.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AlertRouteQueryServiceImpl implements AlertRouteQueryService {

    private final AlertRouteRepository alertRouteRepository;
    private final AlertRouteMapper alertRouteMapper;

    @Override
    public List<AlertRouteResponse> listAlertRoutes(UUID organizationId) {
        return alertRouteRepository.findAllWithBoard(organizationId).stream()
                .map(alertRouteMapper::toResponse)
                .toList();
    }

    @Override
    public Map<String, AlertRouteTarget> getRoutesBySystem(UUID organizationId) {
        Map<String, AlertRouteTarget> routesBySystem = new HashMap<>();
        // Note where the alerts of each mapped system go, under the system's key.
        for (AlertRouteBoardProjection route : alertRouteRepository.findRoutesBySystem(organizationId)) {
            routesBySystem.put(route.getSystemKey(), alertRouteMapper.toTarget(route));
        }
        return routesBySystem;
    }

    @Override
    public Optional<AlertRouteTarget> getDefaultRoute(UUID organizationId) {
        Optional<AlertRouteBoardProjection> defaultRoute = alertRouteRepository.findDefaultRoute(organizationId);
        // Without a default route the alerts of unmapped systems have nowhere to go.
        if (defaultRoute.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(alertRouteMapper.toTarget(defaultRoute.get()));
    }

    @Override
    public List<String> listSystemKeysByPlaybookId(UUID organizationId, UUID playbookId) {
        return alertRouteRepository.findSystemKeysByPlaybookId(organizationId, playbookId);
    }
}

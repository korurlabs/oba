package com.korur.oba.apps.kazan.alertroute.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.alertroute.dto.internal.AlertRouteTarget;
import com.korur.oba.apps.kazan.alertroute.dto.projection.AlertRouteBoardProjection;
import com.korur.oba.apps.kazan.alertroute.dto.projection.AlertRouteListProjection;
import com.korur.oba.apps.kazan.alertroute.dto.request.AlertRouteCreateRequest;
import com.korur.oba.apps.kazan.alertroute.dto.response.AlertRouteResponse;
import com.korur.oba.apps.kazan.alertroute.entity.AlertRoute;

/**
 * Maps alert route entities to DTOs and create requests to entities.
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface AlertRouteMapper {

    /**
     * Maps an alert route creation request to a new entity.
     *
     * The board comes from the board access check, the organization from the
     * checked request header and the default flag from the default handling, all
     * in the service, so none is mapped here. The playbook id is mapped as sent; the
     * service checks it before the entity is built.
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "board", ignore = true)
    @Mapping(target = "organizationId", ignore = true)
    @Mapping(target = "isDefault", ignore = true)
    AlertRoute toEntity(AlertRouteCreateRequest request);

    /**
     * Maps a listed alert route row, board and playbook fields included, to a response DTO.
     */
    AlertRouteResponse toResponse(AlertRouteListProjection route);

    /**
     * Maps the routing columns of one alert route to where its alerts go.
     */
    AlertRouteTarget toTarget(AlertRouteBoardProjection route);
}

package com.korur.oba.apps.otak.event.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.otak.event.constant.service.EventServiceLogConstant.*;

import com.korur.oba.apps.otak.event.dto.request.EventQueryRequest;
import com.korur.oba.apps.otak.event.dto.response.EventDetailResponse;
import com.korur.oba.apps.otak.event.dto.response.EventListResponse;
import com.korur.oba.apps.otak.event.mapper.EventMapper;
import com.korur.oba.apps.otak.event.repository.EventRepository;
import com.korur.oba.apps.otak.event.service.EventQueryService;
import com.korur.oba.apps.otak.event.specification.EventSpecification;
import com.korur.oba.apps.otak.event.validator.EventValidator;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Implementation of event read operations.
 *
 * All methods run within a read-only transaction.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class EventQueryServiceImpl implements EventQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(EventQueryServiceImpl.class);

    private final EventRepository eventRepository;
    private final EventMapper eventMapper;
    private final EventValidator eventValidator;
    private final LoggingService loggingService;
    private final SortResolver sortResolver;

    @Override
    public Page<EventListResponse> list(UUID organizationId, EventQueryRequest request) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, LISTING_EVENTS, organizationId, request);

        eventValidator.ensurePeriodHasToday(request.getPeriod(), request.getToday());

        // The order follows the period: upcoming events read as an agenda, soonest first.
        Pageable pageable = sortResolver.toPageable(request);
        return eventRepository.findAll(EventSpecification.filterBy(organizationId, request), pageable)
                .map(eventMapper::toListResponse);
    }

    @Override
    public EventDetailResponse get(UUID organizationId, UUID eventId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, READING_EVENT, eventId, organizationId);

        return eventMapper.toDetailResponse(eventValidator.ensureEventExists(organizationId, eventId));
    }

    @Override
    public void ensureExists(UUID organizationId, UUID eventId) {
        eventValidator.ensureEventExists(organizationId, eventId);
    }
}

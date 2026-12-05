package com.korur.oba.dojo.dto;

// 1. Framework-level
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 4. Internal
import com.korur.oba.dojo.dto.constant.SortResolverLogConstant;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Builds the Pageable or Sort of a query request and logs, once, a sortBy that was dropped in
 * favour of the request's default sort. The log names the sort applied, since a request may
 * override the default.
 *
 * The sort logic stays pure in QuerySortRequest and QueryRequest; this component is the one place
 * that logs, with a normally injected LoggingService. Services call it instead of building a Sort.
 *
 * The design follows the SortResolver of fepatex.
 */
@Component
@RequiredArgsConstructor
public class SortResolver {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(SortResolver.class);

    private final LoggingService loggingService;

    /**
     * Builds the Pageable of a paginated request, logging a dropped sortBy once.
     *
     * @param request the paginated query request
     * @return the non-null Pageable
     */
    public Pageable toPageable(QueryRequest request) {
        Pageable pageable = request.toPageable();
        logDroppedSortField(request, pageable.getSort());
        return pageable;
    }

    /**
     * Builds the Sort of a sortable request, logging a dropped sortBy once.
     *
     * @param request the sortable query request
     * @return the non-null Sort
     */
    public Sort toSort(QuerySortRequest request) {
        Sort sort = request.toSort();
        logDroppedSortField(request, sort);
        return sort;
    }

    private void logDroppedSortField(QuerySortRequest request, Sort appliedSort) {
        request.resolveDroppedSortField().ifPresent(dropped ->
                loggingService.warn(LOG_PREFIX, LogLayer.HELPER, SortResolverLogConstant.SORT_FIELD_DROPPED,
                        dropped, request.getSortEntityClass().getSimpleName(), appliedSort));
    }
}

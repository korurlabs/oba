package com.korur.oba.dojo.dto;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

// 2. Third-party
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.dto.request.TicketQueryRequest;
import com.korur.oba.apps.kazan.vulnerability.dto.request.VulnerabilityQueryRequest;
import com.korur.oba.dojo.dto.constant.SortResolverLogConstant;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Unit tests of SortResolver, ported from fepatex: the one drop-logging site warns exactly once,
 * naming the dropped field, the entity and the sort applied, and never for a missing or valid
 * sortBy. The sorts themselves come from the requests.
 */
@ExtendWith(MockitoExtension.class)
class SortResolverUnitTest {

    @Mock
    private LoggingService loggingService;

    private SortResolver sortResolver;

    @BeforeEach
    void setUp() {
        sortResolver = new SortResolver(loggingService);
    }

    @Test
    void toSort_unknownField_logsOnceAndFallsBack() {
        TicketQueryRequest request = new TicketQueryRequest();
        request.setSortBy("doesNotExist");

        Sort sort = sortResolver.toSort(request);

        assertThat(sort).isEqualTo(Sort.by(Sort.Order.asc("id")));
        verify(loggingService).warn(any(LogPrefix.class), eq(LogLayer.HELPER),
                eq(SortResolverLogConstant.SORT_FIELD_DROPPED), eq("doesNotExist"), eq("Ticket"), eq(sort));
        verifyNoMoreInteractions(loggingService);
    }

    @Test
    void toSort_validField_doesNotLog() {
        TicketQueryRequest request = new TicketQueryRequest();
        request.setSortBy("title");

        Sort sort = sortResolver.toSort(request);

        assertThat(sort.getOrderFor("title")).isNotNull();
        verifyNoInteractions(loggingService);
    }

    @Test
    void toSort_blankField_doesNotLog() {
        TicketQueryRequest request = new TicketQueryRequest();
        request.setSortBy("   ");

        sortResolver.toSort(request);

        verifyNoInteractions(loggingService);
    }

    @Test
    void toPageable_unknownField_logsTheOverriddenDefaultItApplied() {
        VulnerabilityQueryRequest request = new VulnerabilityQueryRequest();
        request.setSortBy("organizationId");
        request.setPage(2);
        request.setAmount(10);

        Pageable pageable = sortResolver.toPageable(request);

        Sort expected = Sort.by(Sort.Order.desc("impactScore"), Sort.Order.desc("number"), Sort.Order.asc("id"));
        assertThat(pageable.getPageNumber()).isEqualTo(1);
        assertThat(pageable.getPageSize()).isEqualTo(10);
        assertThat(pageable.getSort()).isEqualTo(expected);
        verify(loggingService).warn(any(LogPrefix.class), eq(LogLayer.HELPER),
                eq(SortResolverLogConstant.SORT_FIELD_DROPPED), eq("organizationId"), eq("Vulnerability"),
                eq(expected));
        verifyNoMoreInteractions(loggingService);
    }

    @Test
    void toPageable_validField_doesNotLog() {
        VulnerabilityQueryRequest request = new VulnerabilityQueryRequest();
        request.setSortBy("title");

        sortResolver.toPageable(request);

        verifyNoInteractions(loggingService);
    }
}

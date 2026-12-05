package com.korur.oba.apps.kaya.session.service.impl;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.session.dto.projection.SessionRemoteLinkProjection;
import com.korur.oba.apps.kaya.session.repository.SessionRepository;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SessionQueryServiceImplUnitTest {

    private static final String REMOTE_SESSION_ID = "session_01AbCdEf";

    @Mock
    private SessionRepository sessionRepository;

    @Spy
    private SortResolver sortResolver = new SortResolver(new LoggingService());

    @InjectMocks
    private SessionQueryServiceImpl sessionQueryService;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();

    // An empty IN list is not valid SQL, so an empty side answers without a query.
    /**
     * An empty user list, an empty remote session id list, or both lists null, return no links and never query the
     * repository.
     */
    @Test
    void findRemoteLinks_noUsersOrNoIds_returnsEmptyWithoutAQuery() {
        assertThat(sessionQueryService.findRemoteLinks(organizationId, List.of(), List.of(REMOTE_SESSION_ID)))
                .isEmpty();
        assertThat(sessionQueryService.findRemoteLinks(organizationId, List.of(userId), List.of())).isEmpty();
        assertThat(sessionQueryService.findRemoteLinks(organizationId, null, null)).isEmpty();
        verify(sessionRepository, never()).findRemoteLinks(any(), any(), any());
    }

    /**
     * Repeated user ids and remote session ids are queried once each, as sets, and the repository's rows are returned
     * as they are.
     */
    @Test
    void findRemoteLinks_usersAndIds_returnsTheRepositoryRowsForDistinctValues() {
        SessionRemoteLinkProjection row = mock(SessionRemoteLinkProjection.class);
        when(sessionRepository.findRemoteLinks(organizationId, Set.of(userId), Set.of(REMOTE_SESSION_ID)))
                .thenReturn(List.of(row));

        List<SessionRemoteLinkProjection> result = sessionQueryService.findRemoteLinks(organizationId,
                List.of(userId, userId), List.of(REMOTE_SESSION_ID, REMOTE_SESSION_ID));

        assertThat(result).containsExactly(row);
    }

    // An empty IN list is not valid SQL, so no session ids answer without a query.
    /**
     * An empty or null list of session ids returns no ids and never queries the repository.
     */
    @Test
    void findWaitingSessionIds_noIds_returnsEmptyWithoutAQuery() {
        assertThat(sessionQueryService.findWaitingSessionIds(organizationId, List.of())).isEmpty();
        assertThat(sessionQueryService.findWaitingSessionIds(organizationId, null)).isEmpty();
        verify(sessionRepository, never()).findWaitingSessionIds(any(), any());
    }

    /**
     * Repeated session ids are queried once each, as a set, and only the ids the repository reports as waiting are
     * returned.
     */
    @Test
    void findWaitingSessionIds_ids_returnsTheWaitingOnesForDistinctValues() {
        when(sessionRepository.findWaitingSessionIds(organizationId, Set.of("sess-1", "sess-2")))
                .thenReturn(List.of("sess-2"));

        Set<String> result = sessionQueryService.findWaitingSessionIds(organizationId,
                List.of("sess-1", "sess-2", "sess-1"));

        assertThat(result).containsExactly("sess-2");
    }
}

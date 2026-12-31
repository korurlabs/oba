package com.korur.oba.apps.skills.session.service.impl;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.DisplayName;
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
import com.korur.oba.apps.skills.identity.helper.UserAccessHelper;
import com.korur.oba.apps.skills.identity.service.OrganizationAccessQueryService;
import com.korur.oba.apps.skills.session.dto.internal.SessionReaderInternal;
import com.korur.oba.apps.skills.session.entity.Session;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.apps.skills.session.dto.projection.SessionRemoteLinkProjection;
import com.korur.oba.apps.skills.session.repository.SessionRepository;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SessionQueryServiceImplUnitTest {

    private static final String REMOTE_SESSION_ID = "session_01AbCdEf";

    @Mock
    private SessionRepository sessionRepository;

    @Mock
    private OrganizationAccessQueryService organizationAccessQueryService;

    @Mock
    private UserAccessHelper userAccessHelper;

    @Spy
    private LoggingService loggingService = new LoggingService();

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

    private User caller() {
        return User.builder().id(userId).build();
    }

    private void givenRole(User user, OrganizationMemberRole role) {
        when(organizationAccessQueryService.verifyTenantAccess(user, organizationId))
                .thenReturn(OrganizationMember.builder().role(role).build());
    }

    @Nested
    @DisplayName("Deciding whose sessions a caller reads")
    class GetReader {

        @Test
        @DisplayName("A member reads their own sessions and those of the agents they own")
        void member_withAgents_readsOwnAndOwnedAgentSessions() {
            User user = caller();
            UUID agentId = UUID.randomUUID();
            givenRole(user, OrganizationMemberRole.MEMBER);
            when(userAccessHelper.findOwnedAgentIds(user, organizationId)).thenReturn(Set.of(agentId));

            SessionReaderInternal reader = sessionQueryService.getReader(user, organizationId);

            assertThat(reader.readsEverySession()).isFalse();
            assertThat(reader.userIds()).containsExactlyInAnyOrder(userId, agentId);
        }

        @Test
        @DisplayName("A member without agents reads only their own sessions")
        void member_withoutAgents_readsOnlyOwnSessions() {
            User user = caller();
            givenRole(user, OrganizationMemberRole.MEMBER);
            when(userAccessHelper.findOwnedAgentIds(user, organizationId)).thenReturn(Set.of());

            SessionReaderInternal reader = sessionQueryService.getReader(user, organizationId);

            assertThat(reader.readsEverySession()).isFalse();
            assertThat(reader.userIds()).containsExactly(userId);
        }

        @Test
        @DisplayName("An admin reads every session and no agent list is read")
        void admin_readsEverySession() {
            User user = caller();
            givenRole(user, OrganizationMemberRole.ADMIN);

            SessionReaderInternal reader = sessionQueryService.getReader(user, organizationId);

            assertThat(reader.readsEverySession()).isTrue();
            assertThat(reader.userIds()).containsExactly(userId);
            verifyNoInteractions(userAccessHelper);
        }

        @Test
        @DisplayName("An owner reads every session and no agent list is read")
        void owner_readsEverySession() {
            User user = caller();
            givenRole(user, OrganizationMemberRole.OWNER);

            SessionReaderInternal reader = sessionQueryService.getReader(user, organizationId);

            assertThat(reader.readsEverySession()).isTrue();
            verifyNoInteractions(userAccessHelper);
        }
    }

    @Nested
    @DisplayName("Reading one session for a caller")
    class GetReadableEntityBySessionId {

        private Session sessionOf(UUID recordedBy) {
            return Session.builder().organizationId(organizationId).userId(recordedBy).sessionId(REMOTE_SESSION_ID)
                    .build();
        }

        @Test
        @DisplayName("A member gets their own session")
        void ownSession_returnsTheSession() {
            User user = caller();
            Session session = sessionOf(userId);
            when(sessionRepository.findByOrganizationIdAndSessionId(organizationId, REMOTE_SESSION_ID))
                    .thenReturn(java.util.Optional.of(session));
            givenRole(user, OrganizationMemberRole.MEMBER);
            when(userAccessHelper.findOwnedAgentIds(user, organizationId)).thenReturn(Set.of());

            Session result = sessionQueryService.getReadableEntityBySessionId(user, organizationId,
                    REMOTE_SESSION_ID);

            assertThat(result).isSameAs(session);
        }

        @Test
        @DisplayName("A member gets the session of an agent they own")
        void ownedAgentSession_returnsTheSession() {
            User user = caller();
            UUID agentId = UUID.randomUUID();
            Session session = sessionOf(agentId);
            when(sessionRepository.findByOrganizationIdAndSessionId(organizationId, REMOTE_SESSION_ID))
                    .thenReturn(java.util.Optional.of(session));
            givenRole(user, OrganizationMemberRole.MEMBER);
            when(userAccessHelper.findOwnedAgentIds(user, organizationId)).thenReturn(Set.of(agentId));

            Session result = sessionQueryService.getReadableEntityBySessionId(user, organizationId,
                    REMOTE_SESSION_ID);

            assertThat(result).isSameAs(session);
        }

        @Test
        @DisplayName("Another member's session answers the not-found error of an unknown id")
        void otherMembersSession_throwsNotFound() {
            User user = caller();
            when(sessionRepository.findByOrganizationIdAndSessionId(organizationId, REMOTE_SESSION_ID))
                    .thenReturn(java.util.Optional.of(sessionOf(UUID.randomUUID())));
            givenRole(user, OrganizationMemberRole.MEMBER);
            when(userAccessHelper.findOwnedAgentIds(user, organizationId)).thenReturn(Set.of());

            assertThatThrownBy(() -> sessionQueryService.getReadableEntityBySessionId(user, organizationId,
                    REMOTE_SESSION_ID)).isInstanceOf(NotFoundException.class);
        }

        @Test
        @DisplayName("An admin gets another member's session")
        void admin_otherMembersSession_returnsTheSession() {
            User user = caller();
            Session session = sessionOf(UUID.randomUUID());
            when(sessionRepository.findByOrganizationIdAndSessionId(organizationId, REMOTE_SESSION_ID))
                    .thenReturn(java.util.Optional.of(session));
            givenRole(user, OrganizationMemberRole.ADMIN);

            Session result = sessionQueryService.getReadableEntityBySessionId(user, organizationId,
                    REMOTE_SESSION_ID);

            assertThat(result).isSameAs(session);
        }

        @Test
        @DisplayName("An unknown id throws not found before any membership is read")
        void unknownSession_throwsNotFoundWithoutReadingMembership() {
            User user = caller();
            when(sessionRepository.findByOrganizationIdAndSessionId(organizationId, REMOTE_SESSION_ID))
                    .thenReturn(java.util.Optional.empty());

            assertThatThrownBy(() -> sessionQueryService.getReadableEntityBySessionId(user, organizationId,
                    REMOTE_SESSION_ID)).isInstanceOf(NotFoundException.class);

            verifyNoInteractions(organizationAccessQueryService);
        }
    }

    @Nested
    @DisplayName("The reader's rule for one session")
    class CanRead {

        private final UUID agentId = UUID.randomUUID();

        @Test
        @DisplayName("A reader of every session reads any user's session")
        void readsEverySession_anyUser_true() {
            SessionReaderInternal reader = new SessionReaderInternal(true, Set.of(userId));

            assertThat(reader.canRead(UUID.randomUUID())).isTrue();
        }

        @Test
        @DisplayName("A member reads their own and their agent's sessions only")
        void member_ownAgentAndOther() {
            SessionReaderInternal reader = new SessionReaderInternal(false, Set.of(userId, agentId));

            assertThat(reader.canRead(userId)).isTrue();
            assertThat(reader.canRead(agentId)).isTrue();
            assertThat(reader.canRead(UUID.randomUUID())).isFalse();
        }
    }
}

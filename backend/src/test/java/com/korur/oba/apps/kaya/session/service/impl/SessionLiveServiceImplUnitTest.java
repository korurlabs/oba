package com.korur.oba.apps.kaya.session.service.impl;

// 1. Framework-level
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.session.constant.SessionConstant;
import com.korur.oba.apps.kaya.session.dto.internal.SessionReaderInternal;
import com.korur.oba.apps.kaya.session.dto.response.SessionUpdatedStreamResponse;
import com.korur.oba.apps.kaya.session.event.SessionUpdatedEvent;
import com.korur.oba.apps.kaya.session.mapper.SessionMapper;
import com.korur.oba.apps.kaya.session.service.SessionQueryService;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SessionLiveServiceImplUnitTest {

    private static final String SESSION_ID = "session_01AbCdEf";
    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    @Mock
    private SessionQueryService sessionQueryService;

    @Mock
    private SessionMapper sessionMapper;

    @Mock
    private LoggingService loggingService;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID memberId = UUID.randomUUID();
    private final UUID otherMemberId = UUID.randomUUID();
    private final UUID ownedAgentId = UUID.randomUUID();

    private SessionLiveServiceImpl newService() {
        return new SessionLiveServiceImpl(sessionQueryService, sessionMapper, loggingService,
                Clock.fixed(NOW, ZoneOffset.UTC), Duration.ofMinutes(5));
    }

    private User userOf(UUID id) {
        return User.builder().id(id).build();
    }

    private SessionReaderInternal memberReader() {
        return new SessionReaderInternal(false, Set.of(memberId, ownedAgentId));
    }

    private SessionReaderInternal adminReader() {
        return new SessionReaderInternal(true, Set.of(memberId));
    }

    private SessionUpdatedEvent eventOf(UUID sessionUserId) {
        return new SessionUpdatedEvent(organizationId, SESSION_ID, sessionUserId, NOW);
    }

    /** The frames the emitter holds: a stream not yet bound to a response buffers every send. */
    private String framesOf(SseEmitter emitter) {
        Collection<?> sent = (Collection<?>) ReflectionTestUtils.getField(emitter, "earlySendAttempts");
        StringBuilder frames = new StringBuilder();
        for (Object attempt : sent) {
            frames.append(ReflectionTestUtils.invokeGetterMethod(attempt, "data")).append('|');
        }
        return frames.toString();
    }

    private int countOf(String frames, String eventName) {
        int count = 0;
        int from = frames.indexOf("event:" + eventName);
        while (from >= 0) {
            count++;
            from = frames.indexOf("event:" + eventName, from + 1);
        }
        return count;
    }

    @Nested
    @DisplayName("subscribe")
    class Subscribe {

        @Test
        @DisplayName("A stream is opened with the reader of its member and starts with a heartbeat")
        void member_opensStreamWithHeartbeat() {
            SessionLiveServiceImpl service = newService();
            User member = userOf(memberId);
            when(sessionQueryService.getReader(member, organizationId)).thenReturn(memberReader());

            SseEmitter emitter = service.subscribe(member, organizationId);

            assertThat(countOf(framesOf(emitter), "heartbeat")).isEqualTo(1);
        }

        @Test
        @DisplayName("A failed access check registers no stream, so a later event reaches nobody")
        void accessCheckFails_registersNoStream() {
            SessionLiveServiceImpl service = newService();
            User outsider = userOf(memberId);
            when(sessionQueryService.getReader(outsider, organizationId)).thenThrow(new ForbiddenException());

            assertThatThrownBy(() -> service.subscribe(outsider, organizationId)).isInstanceOf(ForbiddenException.class);

            Object registered = ReflectionTestUtils.getField(service, "emittersByOrganization");
            assertThat((java.util.Map<?, ?>) registered).isEmpty();
        }
    }

    @Nested
    @DisplayName("onSessionUpdated")
    class OnSessionUpdated {

        @Test
        @DisplayName("A member gets no event for another member's session and one for their own")
        void member_getsOnlyTheirOwnSession() {
            SessionLiveServiceImpl service = newService();
            User member = userOf(memberId);
            when(sessionQueryService.getReader(member, organizationId)).thenReturn(memberReader());
            when(sessionMapper.toUpdatedStreamResponse(any(), any()))
                    .thenReturn(new SessionUpdatedStreamResponse(SESSION_ID, NOW));
            SseEmitter emitter = service.subscribe(member, organizationId);

            service.onSessionUpdated(eventOf(otherMemberId));
            assertThat(countOf(framesOf(emitter), "session-updated")).isZero();

            service.onSessionUpdated(eventOf(memberId));
            assertThat(countOf(framesOf(emitter), "session-updated")).isEqualTo(1);
        }

        @Test
        @DisplayName("A member gets the event of a session of an agent they own")
        void member_getsSessionOfOwnedAgent() {
            SessionLiveServiceImpl service = newService();
            User member = userOf(memberId);
            when(sessionQueryService.getReader(member, organizationId)).thenReturn(memberReader());
            when(sessionMapper.toUpdatedStreamResponse(any(), any()))
                    .thenReturn(new SessionUpdatedStreamResponse(SESSION_ID, NOW));
            SseEmitter emitter = service.subscribe(member, organizationId);

            service.onSessionUpdated(eventOf(ownedAgentId));

            assertThat(countOf(framesOf(emitter), "session-updated")).isEqualTo(1);
        }

        @Test
        @DisplayName("An admin gets the events of every member's session while a member's stream of the same organization does not")
        void admin_getsEverySession_memberStreamStaysFiltered() {
            SessionLiveServiceImpl service = newService();
            User admin = userOf(UUID.randomUUID());
            User member = userOf(memberId);
            when(sessionQueryService.getReader(admin, organizationId)).thenReturn(adminReader());
            when(sessionQueryService.getReader(member, organizationId)).thenReturn(memberReader());
            when(sessionMapper.toUpdatedStreamResponse(any(), any()))
                    .thenReturn(new SessionUpdatedStreamResponse(SESSION_ID, NOW));
            SseEmitter adminEmitter = service.subscribe(admin, organizationId);
            SseEmitter memberEmitter = service.subscribe(member, organizationId);

            service.onSessionUpdated(eventOf(otherMemberId));

            assertThat(countOf(framesOf(adminEmitter), "session-updated")).isEqualTo(1);
            assertThat(countOf(framesOf(memberEmitter), "session-updated")).isZero();
        }

        @Test
        @DisplayName("An event of another organization reaches no stream of this one")
        void otherOrganization_reachesNoStream() {
            SessionLiveServiceImpl service = newService();
            User admin = userOf(UUID.randomUUID());
            when(sessionQueryService.getReader(admin, organizationId)).thenReturn(adminReader());
            SseEmitter emitter = service.subscribe(admin, organizationId);

            service.onSessionUpdated(new SessionUpdatedEvent(UUID.randomUUID(), SESSION_ID, memberId, NOW));

            assertThat(countOf(framesOf(emitter), "session-updated")).isZero();
        }
    }

    @Nested
    @DisplayName("sendHeartbeats")
    class SendHeartbeats {

        @Test
        @DisplayName("Every stream gets a heartbeat whatever its reader may read")
        void everyStream_getsAHeartbeat() {
            SessionLiveServiceImpl service = newService();
            User admin = userOf(UUID.randomUUID());
            User member = userOf(memberId);
            when(sessionQueryService.getReader(admin, organizationId)).thenReturn(adminReader());
            when(sessionQueryService.getReader(member, organizationId)).thenReturn(memberReader());
            SseEmitter adminEmitter = service.subscribe(admin, organizationId);
            SseEmitter memberEmitter = service.subscribe(member, organizationId);

            service.sendHeartbeats();

            assertThat(countOf(framesOf(adminEmitter), "heartbeat")).isEqualTo(2);
            assertThat(countOf(framesOf(memberEmitter), "heartbeat")).isEqualTo(2);
            assertThat(framesOf(memberEmitter)).doesNotContain("session-updated");
        }

        @Test
        @DisplayName("The heartbeat runs on the scheduler of its own, not on the shared default one")
        void heartbeat_runsOnTheDedicatedScheduler() throws NoSuchMethodException {
            // Arrange: the scheduled method.
            Method heartbeat = SessionLiveServiceImpl.class.getMethod("sendHeartbeats");

            // Act: read its schedule.
            Scheduled scheduled = heartbeat.getAnnotation(Scheduled.class);

            // Assert: the dedicated scheduler's bean name.
            assertThat(scheduled.scheduler()).isEqualTo(SessionConstant.STREAM_HEARTBEAT_SCHEDULER_BEAN_NAME);
        }
    }
}

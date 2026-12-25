package com.korur.oba.apps.mail.listener;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

// 2. Third-party
import org.mockito.ArgumentCaptor;

// 3. Java SDK
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

// 4. Internal
import com.korur.oba.apps.mail.helper.MailAccountQueueHelper;
import com.korur.oba.apps.mail.properties.MailAccountProperties;
import com.korur.oba.connect.outbox.entity.OutboxEvent;
import com.korur.oba.connect.outbox.enums.OutboxEventType;
import com.korur.oba.connect.outbox.repository.OutboxEventRepository;
import com.korur.oba.connect.outbox.service.impl.OutboxEventServiceImpl;
import com.korur.oba.dojo.config.AsyncConfig;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.time.ClockConfig;
import com.korur.oba.shrine.identity.event.UserEmailChangedEvent;
import com.korur.oba.shrine.organization.event.AccessGrantedEvent;
import com.korur.oba.shrine.organization.event.AccessRevokedEvent;
import com.korur.oba.shrine.organization.event.MemberRoleChangedEvent;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Publishes the events in a real Spring context with the app's own async setup: a queue that runs on another thread, or
 * needs an executor that does not exist, only shows there.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@DisplayName("Queueing mail accounts in a running application")
class MailAccountListenerWiringUnitTest {

    private static final UUID ORGANIZATION_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();

    private final OutboxEventRepository outboxEventRepository = mock(OutboxEventRepository.class);
    private AnnotationConfigApplicationContext context;

    @BeforeEach
    void setUp() {
        when(outboxEventRepository.save(any())).thenAnswer(call -> call.getArgument(0));
        MailAccountProperties properties = new MailAccountProperties();
        properties.setDomains(List.of(ORGANIZATION_ID + ":example.test"));
        context = new AnnotationConfigApplicationContext();
        context.registerBean(MailAccountProperties.class, () -> properties);
        context.registerBean(OutboxEventRepository.class, () -> outboxEventRepository);
        context.registerBean(OrganizationMemberQueryService.class, () -> mock(OrganizationMemberQueryService.class));
        context.register(AsyncConfig.class, ClockConfig.class, LoggingService.class, OutboxEventServiceImpl.class,
                MailAccountQueueHelper.class, MailAccountListener.class);
        context.refresh();
    }

    @AfterEach
    void tearDown() {
        context.close();
    }

    @Nested
    @DisplayName("Publishing a change of a member")
    class PublishEvent {

        static List<Arguments> changes() {
            return List.of(
                    Arguments.of("joining", AccessGrantedEvent.member(USER_ID, ORGANIZATION_ID)),
                    Arguments.of("leaving", AccessRevokedEvent.member(USER_ID, ORGANIZATION_ID)),
                    Arguments.of("another role", new MemberRoleChangedEvent(USER_ID, ORGANIZATION_ID)),
                    Arguments.of("another address", new UserEmailChangedEvent(USER_ID)));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("changes")
        @DisplayName("Every change of a member is stored with the member's id")
        void change_isStored(String name, Object change) {
            // Act: the change.
            context.publishEvent(change);

            // Assert: one event for the mail server.
            ArgumentCaptor<OutboxEvent> event = ArgumentCaptor.forClass(OutboxEvent.class);
            verify(outboxEventRepository).save(event.capture());
            assertThat(event.getValue().getOutboxEventType()).isEqualTo(OutboxEventType.MAIL_ACCOUNT_SYNC);
            assertThat(event.getValue().getPayload()).contains(USER_ID.toString());
        }

        @Test
        @DisplayName("It is stored by the thread that holds the transaction of the change")
        void change_isStoredOnTheSameThread() {
            // Arrange: remember who stores.
            AtomicReference<Thread> storedBy = new AtomicReference<>();
            when(outboxEventRepository.save(any())).thenAnswer(call -> {
                storedBy.set(Thread.currentThread());
                return call.getArgument(0);
            });

            // Act: somebody leaves.
            context.publishEvent(AccessRevokedEvent.member(USER_ID, ORGANIZATION_ID));

            // Assert: this thread.
            assertThat(storedBy.get()).isSameAs(Thread.currentThread());
        }

        @Test
        @DisplayName("An event that cannot be stored fails the change, so nobody leaves with an open mailbox")
        void failure_reachesTheChange() {
            // Arrange: the database refuses.
            doThrow(new IllegalStateException("no database")).when(outboxEventRepository).save(any());

            // Act and Assert: the caller hears of it.
            assertThatThrownBy(() -> context.publishEvent(AccessRevokedEvent.member(USER_ID, ORGANIZATION_ID)))
                    .isInstanceOf(IllegalStateException.class);
        }
    }
}

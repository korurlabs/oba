package com.korur.oba.apps.mail.listener;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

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
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Publishes the events in a real Spring context with the app's own async setup: a queue that runs on another thread, or
 * needs an executor that does not exist, only shows there.
 */
@DisplayName("Queueing mail accounts in a running application")
class MailAccountListenerWiringUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final OutboxEventRepository outboxEventRepository = mock(OutboxEventRepository.class);
    private AnnotationConfigApplicationContext context;

    @BeforeEach
    void setUp() {
        MailAccountProperties properties = new MailAccountProperties();
        properties.setDomains(List.of(organizationId + ":example.test"));
        context = new AnnotationConfigApplicationContext();
        context.registerBean(MailAccountProperties.class, () -> properties);
        context.registerBean(OutboxEventRepository.class, () -> outboxEventRepository);
        context.registerBean(OrganizationMemberQueryService.class, () -> mock(OrganizationMemberQueryService.class));
        context.register(AsyncConfig.class, LoggingService.class, OutboxEventServiceImpl.class,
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

        @Test
        @DisplayName("Joining, leaving, another role and another address are each stored before the change goes on")
        void everyChange_isStoredOnTheSameThread() {
            // Arrange: remember who stores.
            AtomicReference<Thread> storedBy = new AtomicReference<>();
            when(outboxEventRepository.save(any())).thenAnswer(call -> {
                storedBy.set(Thread.currentThread());
                return call.getArgument(0);
            });

            // Act: each change.
            context.publishEvent(AccessGrantedEvent.member(userId, organizationId));
            context.publishEvent(AccessRevokedEvent.member(userId, organizationId));
            context.publishEvent(new MemberRoleChangedEvent(userId, organizationId));
            context.publishEvent(new UserEmailChangedEvent(userId));

            // Assert: four events with the member's id, by the thread that holds the transaction.
            ArgumentCaptor<OutboxEvent> events = ArgumentCaptor.forClass(OutboxEvent.class);
            verify(outboxEventRepository, times(4)).save(events.capture());
            assertThat(events.getAllValues()).allSatisfy(event -> {
                assertThat(event.getOutboxEventType()).isEqualTo(OutboxEventType.MAIL_ACCOUNT_SYNC);
                assertThat(event.getPayload()).contains(userId.toString());
            });
            assertThat(storedBy.get()).isSameAs(Thread.currentThread());
        }

        @Test
        @DisplayName("An event that cannot be stored fails the change, so nobody leaves with an open mailbox")
        void failure_reachesTheChange() {
            // Arrange: the database refuses.
            doThrow(new IllegalStateException("no database")).when(outboxEventRepository).save(any());

            // Act and Assert: the caller hears of it.
            assertThatThrownBy(() -> context.publishEvent(AccessRevokedEvent.member(userId, organizationId)))
                    .isInstanceOf(IllegalStateException.class);
        }
    }
}

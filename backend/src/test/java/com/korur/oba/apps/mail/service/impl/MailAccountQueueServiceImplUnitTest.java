package com.korur.oba.apps.mail.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.helper.MailAccountQueueHelper;
import com.korur.oba.apps.mail.mapper.MailAccountMapper;
import com.korur.oba.apps.mail.properties.MailAccountProperties;
import com.korur.oba.apps.mail.validator.MailboxValidator;
import com.korur.oba.connect.stalwart.properties.StalwartProperties;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ServiceUnavailableException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@DisplayName("Queueing the mail accounts of many members")
class MailAccountQueueServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final User admin = User.builder().id(UUID.randomUUID()).build();
    private final StalwartProperties stalwartProperties = new StalwartProperties();
    private final MailAccountQueueHelper queueHelper = mock(MailAccountQueueHelper.class);

    private MailAccountQueueServiceImpl service;

    @BeforeEach
    void setUp() {
        MailAccountProperties properties = new MailAccountProperties();
        properties.setDomains(List.of(organizationId + ":example.test"));
        stalwartProperties.setInternalUrl("http://stalwart");
        stalwartProperties.setManagementApiKey("API_key");
        service = new MailAccountQueueServiceImpl(stalwartProperties, properties,
                new MailboxValidator(new LoggingService()), queueHelper, new MailAccountMapper(),
                new LoggingService());
    }

    @Nested
    @DisplayName("Queueing an organization")
    class QueueAccounts {

        @Test
        @DisplayName("Every active member is queued, and the administrator is told how many")
        void members_areQueued() {
            // Arrange: three members.
            when(queueHelper.queue(null, organizationId)).thenReturn(3);

            // Act and Assert: all three.
            assertThat(service.queueAccounts(organizationId, admin).queued()).isEqualTo(3);
        }

        @Test
        @DisplayName("An organization without a mail domain is refused instead of queueing nobody")
        void noMailDomain_isRefused() {
            // Act and Assert: the administrator is told.
            assertThatThrownBy(() -> service.queueAccounts(UUID.randomUUID(), admin))
                    .isInstanceOf(ValidationException.class);
            verifyNoInteractions(queueHelper);
        }

        @Test
        @DisplayName("Without the key to manage accounts nobody is queued, and the administrator is told")
        void withoutKey_isRefused() {
            // Arrange: a mail server, and no key.
            stalwartProperties.setManagementApiKey("");

            // Act and Assert: no member waits for an account that never comes.
            assertThatThrownBy(() -> service.queueAccounts(organizationId, admin))
                    .isInstanceOf(ServiceUnavailableException.class);
            verifyNoInteractions(queueHelper);
        }
    }

    @Nested
    @DisplayName("Queueing everybody")
    class QueueAllAccounts {

        @Test
        @DisplayName("Every member of every organization is queued")
        void everybody_isQueued() {
            // Act: Oba has the key.
            service.queueAllAccounts();

            // Assert: once.
            verify(queueHelper).queue(null, null);
        }

        @Test
        @DisplayName("Without the key to manage accounts nothing is queued, and that is no failure")
        void withoutKey_queuesNobody() {
            // Arrange: an installation without mail.
            stalwartProperties.setManagementApiKey("");

            // Act: Oba starts.
            service.queueAllAccounts();

            // Assert: nothing waits in the outbox.
            verifyNoInteractions(queueHelper);
        }
    }
}

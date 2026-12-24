package com.korur.oba.apps.mail.controller;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.dto.response.MailboxCountsResponse;
import com.korur.oba.apps.mail.service.MailboxQueryService;
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("The endpoints that read mail")
class MailboxControllerUnitTest {

    @Mock
    private MailboxQueryService mailboxQueryService;

    @Nested
    @DisplayName("Counting mail")
    class CountMail {

        @Test
        @DisplayName("The service's counts are answered with 200")
        void counts_areAnsweredWith200() {
            // Arrange: the service counts.
            MailboxController controller = new MailboxController(mailboxQueryService, new LoggingService());
            MailboxCountsResponse counts = new MailboxCountsResponse(4, 0, 2, 3);
            when(mailboxQueryService.countMail()).thenReturn(counts);

            // Act: ask for them.
            ResponseEntity<CustomResponse<MailboxCountsResponse>> response = controller.countMail(UUID.randomUUID());

            // Assert: 200 with the counts.
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody().data()).isEqualTo(counts);
        }
    }
}

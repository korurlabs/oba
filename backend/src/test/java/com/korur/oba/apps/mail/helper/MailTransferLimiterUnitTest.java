package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

// 3. Java SDK
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * How many files go to the mail server at the same time.
 */
@DisplayName("MailTransferLimiter")
@Timeout(20)
class MailTransferLimiterUnitTest {

    private final MailTransferLimiter impatient = new MailTransferLimiter(new LoggingService(), Duration.ofMillis(20));

    @Test
    @DisplayName("Four at once for everybody; the fifth is told to try again")
    void everybody_sharesFour() {
        // Arrange: two people with two each.
        MailTransferLimiter.Turn first = impatient.enter("ayla", true);
        impatient.enter("ayla", true);
        impatient.enter("berk", true);
        impatient.enter("berk", true);

        // Act and Assert: nobody else gets one, until one is given back.
        assertThatThrownBy(() -> impatient.enter("cem", true)).isInstanceOfSatisfying(TooManyRequestsException.class,
                refusal -> assertThat(refusal.getRetryAfter()).isPositive());
        first.close();
        impatient.enter("cem", true).close();
    }

    @Test
    @DisplayName("One person gets two, and a mail without files needs none")
    void onePerson_getsTwo() {
        // Arrange: two of one person.
        impatient.enter("ayla", true);
        impatient.enter("ayla", true);

        // Act and Assert: no third one, but text goes on, and so does somebody else.
        assertThatThrownBy(() -> impatient.enter("ayla", true)).isInstanceOf(TooManyRequestsException.class);
        impatient.enter("ayla", false).close();
        impatient.enter("berk", true).close();
    }

    @Test
    @DisplayName("Who waits gets the turn as soon as it is given back")
    void waiting_getsTheTurn() throws Exception {
        // Arrange: a third file of one person that waits.
        MailTransferLimiter patient = new MailTransferLimiter(new LoggingService(), Duration.ofSeconds(15));
        MailTransferLimiter.Turn first = patient.enter("ayla", true);
        patient.enter("ayla", true);
        CompletableFuture<Void> third = CompletableFuture.runAsync(() -> patient.enter("ayla", true).close());
        assertThatThrownBy(() -> third.get(100, TimeUnit.MILLISECONDS))
                .isInstanceOf(java.util.concurrent.TimeoutException.class);

        // Act: one is done.
        first.close();

        // Assert: it went on.
        third.get(10, TimeUnit.SECONDS);
    }
}

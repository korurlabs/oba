package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

// 3. Java SDK
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

// 4. Internal
import com.korur.oba.connect.stalwart.dto.StalwartNewEmail;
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

    private static StalwartNewEmail mail(List<Map<String, String>> files) {
        return new StalwartNewEmail(null, null, null, null, null, null, null, null, null, null, files);
    }

    @Test
    @DisplayName("Four files at once for everybody; the fifth is told to try again")
    void uploads_shareFour() {
        // Arrange: four people with a file each.
        MailTransferLimiter.Turn first = impatient.enterUpload("ayla");
        for (String other : List.of("berk", "cem", "deniz")) {
            impatient.enterUpload(other);
        }

        // Act and Assert: nobody else gets a turn, until one is given back.
        assertThatThrownBy(() -> impatient.enterUpload("ece")).isInstanceOfSatisfying(TooManyRequestsException.class,
                refusal -> assertThat(refusal.getRetryAfter()).isPositive());
        first.close();
        impatient.enterUpload("ece").close();
    }

    @Test
    @DisplayName("One mail with files at a time, and mails without files do not wait for it")
    void mails_shareOne() {
        // Arrange: a mail with a file that is on its way.
        StalwartNewEmail withFile = mail(List.of(Map.of("blobId", "b1")));
        MailTransferLimiter.Turn first = impatient.enterMail("ayla", withFile);

        // Act and Assert: no other one, but text and uploads go on.
        assertThatThrownBy(() -> impatient.enterMail("berk", withFile)).isInstanceOf(TooManyRequestsException.class);
        impatient.enterMail("berk", mail(List.of())).close();
        impatient.enterMail("berk", mail(null)).close();
        impatient.enterUpload("ayla").close();
        first.close();
        impatient.enterMail("berk", withFile).close();
    }

    @Test
    @DisplayName("The files of one person go one after the other instead of being refused")
    void filesOfOnePerson_areQueued() throws Exception {
        // Arrange: one on its way and five that wait.
        MailTransferLimiter patient = new MailTransferLimiter(new LoggingService(), Duration.ofSeconds(15));
        MailTransferLimiter.Turn first = patient.enterUpload("ayla");
        AtomicInteger running = new AtomicInteger();
        AtomicInteger most = new AtomicInteger();
        List<CompletableFuture<Void>> others = new ArrayList<>();
        for (int file = 0; file < 5; file++) {
            others.add(CompletableFuture.runAsync(() -> {
                try (MailTransferLimiter.Turn turn = patient.enterUpload("ayla")) {
                    most.accumulateAndGet(running.incrementAndGet(), Math::max);
                    Thread.yield();
                    running.decrementAndGet();
                }
            }));
        }
        Thread.sleep(100);
        assertThat(most).hasValue(0);

        // Act: the first is done.
        first.close();

        // Assert: all went, never two together.
        for (CompletableFuture<Void> other : others) {
            other.get(10, TimeUnit.SECONDS);
        }
        assertThat(most).hasValue(1);
    }
}

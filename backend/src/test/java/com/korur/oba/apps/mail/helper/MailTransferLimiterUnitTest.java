package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

// 3. Java SDK
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.validator.MailboxValidator;
import com.korur.oba.connect.stalwart.dto.StalwartNewEmail;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-25
 */
@DisplayName("How many files go to the mail server at once")
class MailTransferLimiterUnitTest {

    private static final StalwartNewEmail WITH_FILE = mail(List.of(Map.of("blobId", "b1")));

    // One that gives up soon, and one that waits longer than any of these tests takes
    private final MailTransferLimiter impatient = limiter(Duration.ofMillis(20));
    private final MailTransferLimiter patient = limiter(Duration.ofSeconds(60));

    @Nested
    @DisplayName("Files")
    class EnterUpload {

        @Test
        @DisplayName("With four on their way the fifth is told when to try again")
        void fifthFile_isRefused() {
            // Arrange: four people with a file each.
            occupyUploads(impatient);

            // Act and Assert: nobody else gets a turn.
            assertThatThrownBy(() -> impatient.enterUpload("ece")).isInstanceOfSatisfying(
                    TooManyRequestsException.class, refusal -> assertThat(refusal.getRetryAfter()).isPositive());
        }

        @Test
        @DisplayName("A turn that was given back is free for the next one")
        void closedTurn_isFree() {
            // Arrange: four, of which one is done.
            occupyUploads(impatient).close();

            // Act and Assert: room for one more.
            assertThatCode(() -> impatient.enterUpload("ece")).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("The files of one person go one after the other instead of being refused")
        void filesOfOnePerson_areQueued() throws Exception {
            // Arrange: one on its way and two that wait.
            MailTransferLimiter.Turn first = patient.enterUpload("ayla");
            AtomicInteger running = new AtomicInteger();
            AtomicInteger most = new AtomicInteger();
            CompletableFuture<Void> second = upload("ayla", running, most);
            CompletableFuture<Void> third = upload("ayla", running, most);
            awaitWaiting(2);

            // Act: the first is done.
            first.close();

            // Assert: both went, never together.
            CompletableFuture.allOf(second, third).get(30, TimeUnit.SECONDS);
            assertThat(most).hasValue(1);
        }

        @Test
        @DisplayName("A person with three requests waiting is refused at once")
        void tooManyOfOnePerson_areRefusedAtOnce() throws Exception {
            // Arrange: one on its way, and as many waiting as one person may.
            MailTransferLimiter.Turn first = patient.enterUpload("ayla");
            haveWaiting(MailboxConstant.TRANSFERS_WAITING_PER_PERSON_MAX, "ayla");

            // Act and Assert: the next one does not hold a thread for the minute this limiter waits.
            assertRefusedAtOnce("ayla");
            first.close();
        }

        @Test
        @DisplayName("With twenty requests waiting anybody else is refused at once")
        void tooManyOfEverybody_areRefusedAtOnce() throws Exception {
            // Arrange: four on their way, and as many waiting as may, each for somebody else.
            occupyUploads(patient);
            for (int person = 0; person < MailboxConstant.TRANSFERS_WAITING_MAX; person++) {
                haveWaiting(1, "person-" + person);
            }

            // Act and Assert: somebody new, whom nobody makes wait for a minute.
            assertRefusedAtOnce("ece");
        }

        @Test
        @DisplayName("A request that is stopped while it waits gets no turn")
        void stoppedRequest_isRefused() {
            // Arrange: Ayla's file is on its way, and Oba shuts down.
            patient.enterUpload("ayla");
            Thread.currentThread().interrupt();

            // Act and Assert: refused, and the thread still knows that it has to stop.
            assertThatThrownBy(() -> patient.enterUpload("ayla")).isInstanceOf(TooManyRequestsException.class);
            assertThat(Thread.interrupted()).isTrue();
        }
    }

    @Nested
    @DisplayName("Mails")
    class EnterMail {

        @Test
        @DisplayName("One with files goes at a time")
        void secondMailWithFiles_isRefused() {
            // Arrange: one on its way.
            impatient.enterMail("ayla", WITH_FILE);

            // Act and Assert: no other one.
            assertThatThrownBy(() -> impatient.enterMail("berk", WITH_FILE))
                    .isInstanceOf(TooManyRequestsException.class);
        }

        @Test
        @DisplayName("One without files does not wait for it")
        void mailWithoutFiles_goesAtOnce() {
            // Arrange: a mail with a file is on its way.
            impatient.enterMail("ayla", WITH_FILE);

            // Act and Assert: text goes on.
            assertThatCode(() -> impatient.enterMail("berk", mail(List.of())).close()).doesNotThrowAnyException();
            assertThatCode(() -> impatient.enterMail("berk", mail(null)).close()).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A turn that was given back is free for the next one")
        void closedTurn_isFree() {
            // Arrange: one that arrived.
            impatient.enterMail("ayla", WITH_FILE).close();

            // Act and Assert: the next one goes.
            assertThatCode(() -> impatient.enterMail("berk", WITH_FILE)).doesNotThrowAnyException();
        }
    }

    private static MailTransferLimiter limiter(Duration maxWait) {
        LoggingService loggingService = new LoggingService();
        return new MailTransferLimiter(new MailboxValidator(loggingService), loggingService, maxWait);
    }

    private static StalwartNewEmail mail(List<Map<String, String>> files) {
        return new StalwartNewEmail(null, null, null, null, null, null, null, null, null, null, files);
    }

    private static MailTransferLimiter.Turn occupyUploads(MailTransferLimiter limiter) {
        for (String person : List.of("berk", "cem", "deniz")) {
            limiter.enterUpload(person);
        }
        return limiter.enterUpload("filiz");
    }

    private CompletableFuture<Void> upload(String person, AtomicInteger running, AtomicInteger most) {
        CompletableFuture<Void> done = new CompletableFuture<>();
        Thread.startVirtualThread(() -> {
            try (MailTransferLimiter.Turn turn = patient.enterUpload(person)) {
                most.accumulateAndGet(running.incrementAndGet(), Math::max);
                Thread.yield();
                running.decrementAndGet();
                done.complete(null);
            } catch (RuntimeException exception) {
                done.completeExceptionally(exception);
            }
        });
        return done;
    }

    private void haveWaiting(int requests, String person) throws InterruptedException {
        for (int request = 0; request < requests; request++) {
            int before = countWaiting();
            upload(person, new AtomicInteger(), new AtomicInteger());
            awaitWaiting(before + 1);
        }
    }

    private void awaitWaiting(int requests) throws InterruptedException {
        Instant end = Instant.now().plusSeconds(30);
        while (countWaiting() < requests) {
            assertThat(Instant.now()).isBefore(end);
            Thread.sleep(5);
        }
    }

    private int countWaiting() {
        return ((List<?>) ReflectionTestUtils.getField(patient, "waiting")).size();
    }

    private void assertRefusedAtOnce(String person) {
        Instant asked = Instant.now();
        assertThatThrownBy(() -> patient.enterUpload(person)).isInstanceOf(TooManyRequestsException.class);
        assertThat(Duration.between(asked, Instant.now())).isLessThan(Duration.ofSeconds(30));
    }
}

package com.korur.oba.apps.skills.session.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

// 3. Java SDK
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

// 4. Internal
import com.korur.oba.apps.skills.session.constant.SessionConstant;
import com.korur.oba.apps.skills.support.AbstractSessionIT;
import com.korur.oba.apps.skills.support.SseTestClient;
import com.korur.oba.apps.skills.support.SseTestClient.Frame;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.support.TestJwtDecoderConfiguration;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The live stream on a real server (random port, real HTTP), so the servlet container's async
 * handling and Spring Security's treatment of the async dispatch run for real, which MockMvc does
 * not redispatch. The shared integration context provides the server and the one-second heartbeat,
 * so that the periodic send can be seen, and the server shuts down at once so that a connection the
 * server has not yet noticed as closed does not hold up the end of the test run for the
 * graceful-shutdown period.
 */
class SessionStreamIT extends AbstractSessionIT {

    private static final Duration WAIT = Duration.ofSeconds(10);

    @LocalServerPort
    private int port;

    @Autowired
    @Qualifier(ScheduledAnnotationBeanPostProcessor.DEFAULT_TASK_SCHEDULER_BEAN_NAME)
    private ThreadPoolTaskScheduler defaultScheduler;

    @Autowired
    @Qualifier(SessionConstant.STREAM_HEARTBEAT_SCHEDULER_BEAN_NAME)
    private ThreadPoolTaskScheduler heartbeatScheduler;

    private SseTestClient open(Tenant tenant, Person person) {
        return SseTestClient.open(port, "/skills/stream", Map.of(
                "Authorization", "Bearer " + TestJwtDecoderConfiguration.tokenOf(person.keycloakId(), person.email()),
                "X-Organization-ID", tenant.id()));
    }

    private void awaitOpen(SseTestClient stream) {
        await().atMost(WAIT).until(() -> !stream.framesNamed("heartbeat").isEmpty());
    }

    private void awaitSessionUpdated(SseTestClient stream, String session) {
        await().atMost(WAIT).until(() -> stream.framesNamed("session-updated").stream()
                .anyMatch(frame -> frame.data().contains("\"" + session + "\"")));
    }

    private void awaitNoSessionUpdated(SseTestClient stream) {
        await().during(Duration.ofMillis(700)).atMost(WAIT)
                .until(() -> stream.framesNamed("session-updated").isEmpty());
    }

    // Events are published off the request thread and may arrive in any order, so the absence of
    // one session's frame is proven only by waiting a while, not by the arrival of another's.
    private void awaitNoFrameFor(SseTestClient stream, String session) {
        await().during(Duration.ofMillis(700)).atMost(WAIT)
                .until(() -> stream.frames().stream().noneMatch(frame -> frame.data().contains(session)));
    }

    @Test
    void open_answersEventStreamAndHeartbeatAtOnce() throws Exception {
        Tenant tenant = newTenant();
        Person ada = signIn(tenant, "ada");

        try (SseTestClient stream = open(tenant, ada)) {
            awaitOpen(stream);

            assertEquals(200, stream.status());
            assertTrue(stream.contentType().startsWith(MediaType.TEXT_EVENT_STREAM_VALUE), stream.contentType());
            assertTrue(stream.framesNamed("heartbeat").get(0).data().contains("\"at\""), stream.frames().toString());
        }
    }

    @Test
    void heartbeat_repeatsWhileTheStreamIsIdle() throws Exception {
        Tenant tenant = newTenant();
        Person ada = signIn(tenant, "ada");

        try (SseTestClient stream = open(tenant, ada)) {
            await().atMost(WAIT).until(() -> stream.framesNamed("heartbeat").size() >= 3);

            assertTrue(stream.framesNamed("session-updated").isEmpty());
        }
    }

    /**
     * Purpose:
     * A slow job holds the one thread of the default scheduler; the heartbeat must not wait behind it, or a
     * proxy could close an idle stream.
     *
     * Bigger picture:
     * Until the release, the blocker or a job ahead of it holds the one default thread, so it does not matter
     * whether the blocker has started. The blocker's own limit is twice the only wait that follows, so it
     * cannot give the thread back while the heartbeats are still being counted.
     *
     * Overdue heartbeats on the default thread could still run ahead of the blocker, so frames alone prove
     * nothing: the heartbeat's own scheduler must have run them. The assertions run inside the wait, so a
     * time-out reports the frames and the scheduler's count.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-20
     * @updated 2026-12-22
     */
    @Test
    @DisplayName("An open stream keeps receiving heartbeats while a slow job holds the default scheduler")
    void heartbeat_continuesWhileTheDefaultSchedulerIsBusy() throws Exception {
        // Arrange
        // A member of an organization is signed in, and a latch decides when the slow job ends.
        Tenant tenant = newTenant();
        Person ada = signIn(tenant, "ada");
        CountDownLatch release = new CountDownLatch(1);

        try (SseTestClient stream = open(tenant, ada)) {
            // The heartbeat sent on subscribing comes from the request, so it must arrive before the count starts.
            awaitOpen(stream);

            // Act
            // Hold the one default thread until the release, for at most twice the wait below.
            defaultScheduler.submit(() -> {
                try {
                    release.await(WAIT.multipliedBy(2).toMillis(), TimeUnit.MILLISECONDS);
                } catch (InterruptedException interrupted) {
                    // rule-10-no-op -- reason: only a scheduler shutdown interrupts the blocker; the flag is restored so the pool can stop, and there is no result to report.
                    Thread.currentThread().interrupt();
                }
            });
            try {
                // Heartbeats received and heartbeat runs completed so far; only growth from here on counts.
                int heartbeatsAtStart = stream.framesNamed("heartbeat").size();
                long runsAtStart = heartbeatScheduler.getScheduledThreadPoolExecutor().getCompletedTaskCount();

                // Assert
                // The heartbeat's own scheduler must have run the new heartbeats, not the default thread.
                await().atMost(WAIT).untilAsserted(() -> {
                    int heartbeats = stream.framesNamed("heartbeat").size();
                    long runs = heartbeatScheduler.getScheduledThreadPoolExecutor().getCompletedTaskCount();
                    String observed = "heartbeats received: " + heartbeatsAtStart + " at the start, " + heartbeats
                            + " now; runs completed by the heartbeat scheduler: " + runsAtStart + " at the start, "
                            + runs + " now; frames: " + stream.frames();

                    assertTrue(heartbeats >= heartbeatsAtStart + 3, observed);
                    assertTrue(runs >= runsAtStart + 3, observed);
                });
            } finally {
                // Give the default thread back to the jobs of the shared application, also after a failure.
                release.countDown();
            }
        }
    }

    @Test
    void ingestBatch_sendsSessionUpdatedToTheOrganizationsStream() throws Exception {
        Tenant tenant = newTenant();
        Person ada = signIn(tenant, "ada");
        Machine laptop = registerMachine(tenant, ada, "laptop");

        try (SseTestClient stream = open(tenant, ada)) {
            awaitOpen(stream);

            String session = ingestSession(laptop, remote(), 3);

            awaitSessionUpdated(stream, session);
            Frame update = stream.framesNamed("session-updated").get(0);
            assertTrue(update.data().contains("\"sessionId\":\"" + session + "\""), update.data());
            assertTrue(update.data().contains("\"lastEventAt\":\"" + BASE_TIME.plusSeconds(3) + "\""), update.data());
        }
    }

    @Test
    void ingestBatch_isNeverSentToAnotherOrganizationsStream() throws Exception {
        Tenant tenant = newTenant();
        Tenant other = newTenant();
        Person ada = signIn(tenant, "ada");
        Person bob = signIn(other, "bob");
        Machine laptop = registerMachine(tenant, ada, "laptop");

        try (SseTestClient own = open(tenant, ada); SseTestClient foreign = open(other, bob)) {
            awaitOpen(own);
            awaitOpen(foreign);

            String session = ingestSession(laptop, remote(), 2);

            awaitSessionUpdated(own, session);
            awaitNoSessionUpdated(foreign);
            assertTrue(foreign.frames().stream().noneMatch(frame -> frame.data().contains(session)), foreign.frames().toString());
        }
    }

    private SseTestClient openAsAdmin(Tenant tenant) {
        User admin = tenant.admin().getUser();
        return SseTestClient.open(port, "/skills/stream", Map.of(
                "Authorization", "Bearer " + TestJwtDecoderConfiguration.tokenOf(admin.getKeycloakId(), admin.getEmail()),
                "X-Organization-ID", tenant.id()));
    }

    @Test
    void severalStreamsOfOneOrganization_everyStreamThatMayReadTheSessionReceivesTheEvent() throws Exception {
        Tenant tenant = newTenant();
        Person ada = signIn(tenant, "ada");
        Machine laptop = registerMachine(tenant, ada, "laptop");

        try (SseTestClient first = open(tenant, ada); SseTestClient second = open(tenant, ada);
                SseTestClient admin = openAsAdmin(tenant)) {
            awaitOpen(first);
            awaitOpen(second);
            awaitOpen(admin);

            String session = ingestSession(laptop, remote(), 1);

            awaitSessionUpdated(first, session);
            awaitSessionUpdated(second, session);
            awaitSessionUpdated(admin, session);
        }
    }

    @Test
    void memberStream_getsNoEventForAnotherMembersSessionAndOneForTheirOwn() throws Exception {
        Tenant tenant = newTenant();
        Person ada = signIn(tenant, "ada");
        Person cy = signIn(tenant, "cy");
        Machine adaLaptop = registerMachine(tenant, ada, "ada-laptop");
        Machine cyLaptop = registerMachine(tenant, cy, "cy-laptop");

        try (SseTestClient adaStream = open(tenant, ada)) {
            awaitOpen(adaStream);

            String cySession = ingestSession(cyLaptop, remote(), 2);
            String adaSession = ingestSession(adaLaptop, remote(), 2);

            awaitSessionUpdated(adaStream, adaSession);
            awaitNoFrameFor(adaStream, cySession);
            assertTrue(adaStream.frames().stream().noneMatch(frame -> frame.data().contains(cySession)),
                    adaStream.frames().toString());
        }
    }

    @Test
    void adminStream_getsTheEventsOfEveryMembersSession() throws Exception {
        Tenant tenant = newTenant();
        Person ada = signIn(tenant, "ada");
        Person cy = signIn(tenant, "cy");
        Machine adaLaptop = registerMachine(tenant, ada, "ada-laptop");
        Machine cyLaptop = registerMachine(tenant, cy, "cy-laptop");

        try (SseTestClient admin = openAsAdmin(tenant)) {
            awaitOpen(admin);

            String adaSession = ingestSession(adaLaptop, remote(), 1);
            String cySession = ingestSession(cyLaptop, remote(), 1);

            awaitSessionUpdated(admin, adaSession);
            awaitSessionUpdated(admin, cySession);
        }
    }

    @Test
    void memberStream_heartbeatsContinueWhileAnotherMembersSessionChanges() throws Exception {
        Tenant tenant = newTenant();
        Person ada = signIn(tenant, "ada");
        Person cy = signIn(tenant, "cy");
        Machine cyLaptop = registerMachine(tenant, cy, "cy-laptop");

        try (SseTestClient adaStream = open(tenant, ada)) {
            awaitOpen(adaStream);

            ingestSession(cyLaptop, remote(), 1);

            await().atMost(WAIT).until(() -> adaStream.framesNamed("heartbeat").size() >= 3);
            assertTrue(adaStream.framesNamed("session-updated").isEmpty(), adaStream.frames().toString());
        }
    }

    @Test
    void laterBatchOfTheSameSession_announcesTheSessionAgain() throws Exception {
        Tenant tenant = newTenant();
        Person ada = signIn(tenant, "ada");
        Machine laptop = registerMachine(tenant, ada, "laptop");
        String remote = remote();
        String session = ingestSession(laptop, remote, 2);

        try (SseTestClient stream = open(tenant, ada)) {
            awaitOpen(stream);

            send(laptop.token(), batch(laptop, session, remote, events(3, 4))).andExpect(status().isOk());

            awaitSessionUpdated(stream, session);
        }
    }

    @Test
    void linkAddLinkRemoveAndSessionDelete_eachSendSessionUpdated() throws Exception {
        Tenant tenant = newTenant();
        Person ada = signIn(tenant, "ada");
        Machine laptop = registerMachine(tenant, ada, "laptop");
        String session = ingestSession(laptop, remote(), 2);

        try (SseTestClient stream = open(tenant, ada)) {
            awaitOpen(stream);

            String linkId = read(mockMvc.perform(in(tenant, post("/skills/sessions/" + session + "/links"), ada.jwt(),
                            "{\"kind\":\"KAZAN_TICKET\",\"reference\":\"SEN-1\"}"))
                    .andExpect(status().isCreated()).andReturn(), "$.data.id");
            await().atMost(WAIT).until(() -> stream.framesNamed("session-updated").size() >= 1);

            mockMvc.perform(in(tenant, delete("/skills/sessions/" + session + "/links/" + linkId), ada.jwt(), null)).andExpect(status().isOk());
            await().atMost(WAIT).until(() -> stream.framesNamed("session-updated").size() >= 2);

            mockMvc.perform(in(tenant, delete("/skills/sessions/" + session), ada.jwt(), null)).andExpect(status().isOk());
            await().atMost(WAIT).until(() -> stream.framesNamed("session-updated").size() >= 3);

            List<Frame> updates = stream.framesNamed("session-updated");
            assertTrue(updates.get(0).data().contains("\"lastEventAt\":\"" + BASE_TIME.plusSeconds(2) + "\""), updates.get(0).data());
            assertTrue(updates.get(2).data().contains("\"sessionId\":\"" + session + "\""), updates.get(2).data());
            assertTrue(updates.get(2).data().contains("\"lastEventAt\":null") || !updates.get(2).data().contains("lastEventAt\":\"2"),
                    "a delete carries no last event time: " + updates.get(2).data());
        }
    }

    @Test
    void rejectedLink_sendsNothing() throws Exception {
        Tenant tenant = newTenant();
        Person ada = signIn(tenant, "ada");
        Machine laptop = registerMachine(tenant, ada, "laptop");
        String session = ingestSession(laptop, remote(), 1);

        try (SseTestClient stream = open(tenant, ada)) {
            awaitOpen(stream);

            mockMvc.perform(in(tenant, post("/skills/sessions/" + session + "/links"), ada.jwt(),
                    "{\"kind\":\"KAZAN_TICKET\",\"reference\":\"nope\"}")).andExpect(status().isUnprocessableEntity());

            awaitNoSessionUpdated(stream);
        }
    }

    @Test
    void closedStream_isDroppedAndLaterEventsStillReachTheOthers() throws Exception {
        Tenant tenant = newTenant();
        Person ada = signIn(tenant, "ada");
        Machine laptop = registerMachine(tenant, ada, "laptop");

        try (SseTestClient staying = open(tenant, ada)) {
            SseTestClient leaving = open(tenant, ada);
            awaitOpen(staying);
            awaitOpen(leaving);
            leaving.close();

            String first = ingestSession(laptop, remote(), 1);
            String second = ingestSession(laptop, remote(), 1);

            awaitSessionUpdated(staying, first);
            awaitSessionUpdated(staying, second);
            assertNull(staying.failure());
        }
    }

    @Test
    void withoutJwt_answers401() throws Exception {
        Tenant tenant = newTenant();

        try (SseTestClient stream = SseTestClient.open(port, "/skills/stream", Map.of("X-Organization-ID", tenant.id()))) {
            await().atMost(WAIT).until(() -> stream.status() != 0);

            assertEquals(401, stream.status());
        }
    }

    @Test
    void memberOfAnotherOrganization_answers403() throws Exception {
        Tenant tenant = newTenant();
        Tenant other = newTenant();
        Person bob = signIn(other, "bob");

        try (SseTestClient stream = open(tenant, bob)) {
            await().atMost(WAIT).until(() -> stream.status() != 0);

            assertEquals(403, stream.status());
        }
    }

    @Test
    void withoutOrganizationHeader_answers400() throws Exception {
        Tenant tenant = newTenant();
        Person ada = signIn(tenant, "ada");

        try (SseTestClient stream = SseTestClient.open(port, "/skills/stream",
                Map.of("Authorization", "Bearer " + TestJwtDecoderConfiguration.tokenOf(ada.keycloakId(), ada.email())))) {
            await().atMost(WAIT).until(() -> stream.status() != 0);

            assertEquals(400, stream.status());
        }
    }
}

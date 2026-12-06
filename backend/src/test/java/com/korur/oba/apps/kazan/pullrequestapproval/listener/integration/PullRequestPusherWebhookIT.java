package com.korur.oba.apps.kazan.pullrequestapproval.listener.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

// 4. Internal
import com.korur.oba.apps.kazan.pullrequestapproval.repository.PullRequestPusherRepository;
import com.korur.oba.connect.github.mock_data.GithubWebhookMocks;
import com.korur.oba.support.ObaIntegrationTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * GitHub deliveries of pull request pushes end to end, signed as GitHub signs them, through the webhook
 * controller and the pusher listener to the database: every opened or pushed pull request of the
 * installation gets its sender recorded as a pusher, whoever opened it, so the approval check refuses that
 * account's approval. A redelivery of the same delivery id records nothing twice.
 */
class PullRequestPusherWebhookIT extends ObaIntegrationTest {

    private static final String WEBHOOK = "/kazan/integrations/github";
    private static final int NUMBER = 17;
    private static final String FIRST_SHA = "1111111111111111111111111111111111111111";
    private static final String SECOND_SHA = "2222222222222222222222222222222222222222";

    @Autowired
    private PullRequestPusherRepository pullRequestPusherRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private final List<String> repositories = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (String repository : repositories) {
            jdbcTemplate.update("DELETE FROM kazan.pull_request_pushers WHERE repository_full_name = ?", repository);
        }
    }

    /**
     * A signed opened delivery records its sender as an OPENED pusher of the pull request, with the head commit and the
     * delivery id, so the approval check can refuse that account's approval.
     */
    @Test
    void openedDelivery_recordsTheSenderAsOpenedPusher() throws Exception {
        // Arrange
        String repository = repository();
        String deliveryId = UUID.randomUUID().toString();

        // Act
        deliver(deliveryId, pullRequest("opened", repository, FIRST_SHA));

        // Assert
        assertThat(pushers(repository)).containsExactly(Map.of("action", "OPENED", "sender_login", "ada-dev",
                "head_sha", FIRST_SHA, "github_delivery_id", deliveryId));
    }

    /**
     * A signed synchronize delivery, a push to the pull request, records its sender as a SYNCHRONIZE pusher with the
     * new head commit and the delivery id.
     */
    @Test
    void synchronizeDelivery_recordsTheSenderAsSynchronizePusher() throws Exception {
        // Arrange
        String repository = repository();
        String deliveryId = UUID.randomUUID().toString();

        // Act
        deliver(deliveryId, pullRequest("synchronize", repository, SECOND_SHA));

        // Assert
        assertThat(pushers(repository)).containsExactly(Map.of("action", "SYNCHRONIZE", "sender_login", "ada-dev",
                "head_sha", SECOND_SHA, "github_delivery_id", deliveryId));
    }

    /**
     * A closed delivery is accepted but records no pusher, since only an opened or pushed pull request records its
     * sender.
     */
    @Test
    void closedDelivery_recordsNoPusher() throws Exception {
        // Arrange
        String repository = repository();

        // Act
        deliver(UUID.randomUUID().toString(), pullRequest("closed", repository, FIRST_SHA));

        // Assert
        assertThat(pushers(repository)).isEmpty();
    }

    /**
     * A redelivery of the opened delivery after a push adds no row: the pull request keeps exactly one row for the
     * opened delivery and one for the push.
     */
    @Test
    void redelivery_recordsThePusherOnce() throws Exception {
        // Arrange
        String repository = repository();
        String opened = UUID.randomUUID().toString();
        String pushed = UUID.randomUUID().toString();
        deliver(opened, pullRequest("opened", repository, FIRST_SHA));
        deliver(pushed, pullRequest("synchronize", repository, SECOND_SHA));

        // Act
        deliver(opened, pullRequest("opened", repository, FIRST_SHA));

        // Assert
        assertThat(pushers(repository)).extracting((Map<String, Object> row) -> row.get("github_delivery_id"))
                .containsExactlyInAnyOrder(opened, pushed);
    }

    /**
     * A second insert with a delivery id already stored inserts nothing and returns 0, even with another action and
     * sender, so the first sender of that delivery stays the only row.
     */
    @Test
    void insertIfAbsent_sameDeliveryIdTwice_storesOneRow() {
        // Arrange
        String repository = repository();
        String deliveryId = UUID.randomUUID().toString();

        // Act
        int first = inTransaction(() -> pullRequestPusherRepository.insertIfAbsent(deliveryId, repository, NUMBER,
                "OPENED", "ada-dev", FIRST_SHA, now(), GITHUB_WEBHOOK_ORGANIZATION_ID));
        int again = inTransaction(() -> pullRequestPusherRepository.insertIfAbsent(deliveryId, repository, NUMBER,
                "SYNCHRONIZE", "mallory", FIRST_SHA, now(), GITHUB_WEBHOOK_ORGANIZATION_ID));

        // Assert
        assertThat(first).isEqualTo(1);
        assertThat(again).isZero();
        assertThat(jdbcTemplate.queryForList(
                "SELECT sender_login FROM kazan.pull_request_pushers WHERE github_delivery_id = ?", String.class,
                deliveryId)).containsExactly("ada-dev");
    }

    // ── Deliveries ──────────────────────────────────────────────────────────

    /** Sends the body signed with the webhook secret, as GitHub does, and expects it accepted. */
    private void deliver(String deliveryId, String body) throws Exception {
        byte[] bytes = GithubWebhookMocks.bytes(body);
        MockHttpServletRequestBuilder request = post(WEBHOOK)
                .header("X-GitHub-Event", "pull_request")
                .header("X-GitHub-Delivery", deliveryId)
                .header("User-Agent", "GitHub-Hookshot/0a1b2c3")
                .header("X-Hub-Signature-256", GithubWebhookMocks.sign(GITHUB_WEBHOOK_SECRET, bytes))
                .contentType(MediaType.APPLICATION_JSON)
                .content(bytes);
        mockMvc.perform(request).andExpect(status().isOk());
    }

    /** A pull_request delivery of the App's installation, sent by ada-dev, for pull request NUMBER. */
    private static String pullRequest(String action, String repository, String headSha) {
        return """
                {"action":"%s","number":%d,"installation":{"id":%s,"node_id":"MDIz"},
                 "repository":{"id":42,"full_name":"%s","private":true,"default_branch":"main"},
                 "sender":{"login":"ada-dev","type":"User","id":7},
                 "pull_request":{"number":%d,"title":"Fix the menu","state":"open","draft":false,
                  "merged_at":null,"updated_at":"2026-11-29T09:00:00Z","user":{"login":"ada-dev","type":"User"},
                  "head":{"ref":"feat/menu","sha":"%s","label":"acme:feat/menu"},
                  "base":{"ref":"main","sha":"%s"},"html_url":"https://github.com/%s/pull/%d"}}
                """.formatted(action, NUMBER, GithubWebhookMocks.INSTALLATION_ID, repository, NUMBER, headSha,
                "b".repeat(40), repository, NUMBER);
    }

    // ── Reads and fixtures ──────────────────────────────────────────────────

    private List<Map<String, Object>> pushers(String repository) {
        return jdbcTemplate.queryForList("SELECT action::text AS action, sender_login, head_sha, github_delivery_id "
                + "FROM kazan.pull_request_pushers WHERE repository_full_name = ? AND pr_number = ? "
                + "AND organization_id = ?", repository, NUMBER, GITHUB_WEBHOOK_ORGANIZATION_ID);
    }

    private String repository() {
        String repository = "korurlabs/pusher-" + uniqueSuffix();
        repositories.add(repository);
        return repository;
    }

    private <T> T inTransaction(Supplier<T> work) {
        return new TransactionTemplate(transactionManager).execute((TransactionStatus status) -> work.get());
    }

    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }
}

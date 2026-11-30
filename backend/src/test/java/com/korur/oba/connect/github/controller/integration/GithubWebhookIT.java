package com.korur.oba.connect.github.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.github.dto.event.GithubPullRequestEvent;
import com.korur.oba.connect.github.mock_data.GithubWebhookMocks;
import com.korur.oba.dojo.security.constant.SecurityConstant;
import com.korur.oba.shrine.agent.support.AbstractAgentIT;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;
import com.korur.oba.support.TestJwtDecoderConfiguration;

/**
 * The GitHub webhook end to end, through the real filter chains: a delivery signed with the webhook
 * secret reaches the controller and raises its event for the configured organization; a wrong,
 * missing or oversized one is answered 401 by the webhook chain, whatever its delivery id. A signed
 * delivery whose X-GitHub-Delivery is missing or no GUID is answered 400. A Keycloak JWT or an agent token
 * that other paths accept opens nothing here, and the signature opens no other path.
 */
@RecordApplicationEvents
class GithubWebhookIT extends AbstractAgentIT {

    private static final String WEBHOOK = "/kazan/integrations/github";

    @Autowired
    private ApplicationEvents applicationEvents;

    /**
     * A delivery as GitHub sends it; a null delivery id leaves the X-GitHub-Delivery header out.
     */
    private static MockHttpServletRequestBuilder delivery(String path, String event, String deliveryId, byte[] body) {
        MockHttpServletRequestBuilder request = post(path)
                .header("X-GitHub-Event", event)
                .header("User-Agent", "GitHub-Hookshot/0a1b2c3")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
        return deliveryId == null ? request : request.header("X-GitHub-Delivery", deliveryId);
    }

    private static MockHttpServletRequestBuilder signed(String event, String deliveryId, byte[] body) {
        return delivery(WEBHOOK, event, deliveryId, body)
                .header("X-Hub-Signature-256", GithubWebhookMocks.sign(GITHUB_WEBHOOK_SECRET, body));
    }

    private static String newDeliveryId() {
        return UUID.randomUUID().toString();
    }

    private List<GithubPullRequestEvent> pullRequestEvents(String deliveryId) {
        return applicationEvents.stream(GithubPullRequestEvent.class)
                .filter((GithubPullRequestEvent event) -> deliveryId.equals(event.context().deliveryId()))
                .toList();
    }

    @Test
    void signedPullRequest_answers200AndPublishesItsEventForTheConfiguredOrganization() throws Exception {
        String deliveryId = newDeliveryId();
        byte[] body = GithubWebhookMocks.bytes(GithubWebhookMocks.pullRequest("synchronize", null));

        mockMvc.perform(signed("pull_request", deliveryId, body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.event").value("pull_request"))
                .andExpect(jsonPath("$.data.published").value(true));

        List<GithubPullRequestEvent> events = pullRequestEvents(deliveryId);
        assertThat(events).hasSize(1);
        assertThat(events.getFirst().context().organizationId()).isEqualTo(GITHUB_WEBHOOK_ORGANIZATION_ID);
        assertThat(events.getFirst().context().action()).isEqualTo("synchronize");
        assertThat(events.getFirst().number()).isEqualTo(17);
        assertThat(events.getFirst().headSha()).isEqualTo("head-sha-1");
    }

    @Test
    void signedPing_answers200AndPublishesNothing() throws Exception {
        byte[] body = GithubWebhookMocks.bytes("{\"zen\":\"Keep it logically awesome.\",\"hook_id\":1}");

        mockMvc.perform(signed("ping", newDeliveryId(), body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.published").value(false));

        assertThat(applicationEvents.stream(GithubPullRequestEvent.class)).isEmpty();
    }

    @Test
    void signedUnreadableBodyOfSubscribedEvent_answers400WithTheDeliveryCode() throws Exception {
        byte[] body = GithubWebhookMocks.bytes("{\"action\":\"opened\"}");

        mockMvc.perform(signed("pull_request", newDeliveryId(), body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("GHB_API_001"));
    }

    @Test
    void signedDeliveryWithoutDeliveryId_answers400WithTheDeliveryIdCodeAndPublishesNothing() throws Exception {
        byte[] body = GithubWebhookMocks.bytes(GithubWebhookMocks.pullRequest("opened", null));

        mockMvc.perform(signed("pull_request", null, body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("GHB_API_002"));

        assertThat(applicationEvents.stream(GithubPullRequestEvent.class)).isEmpty();
    }

    @Test
    void signedDeliveryWithOverLongOrMalformedDeliveryId_answers400WithTheDeliveryIdCode() throws Exception {
        byte[] body = GithubWebhookMocks.bytes(GithubWebhookMocks.pullRequest("opened", null));
        String overLong = newDeliveryId() + "-" + "a".repeat(28);

        mockMvc.perform(signed("pull_request", overLong, body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("GHB_API_002"));
        mockMvc.perform(signed("pull_request", " ", body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("GHB_API_002"));
        mockMvc.perform(signed("ping", "not-a-guid", GithubWebhookMocks.bytes("{\"zen\":\"Speak like a human.\"}")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("GHB_API_002"));

        assertThat(applicationEvents.stream(GithubPullRequestEvent.class)).isEmpty();
    }

    @Test
    void unsignedDeliveryWithBadDeliveryId_answers401LikeAnyUnsignedOne() throws Exception {
        // The signature is checked first, so a caller without the secret cannot learn which check failed.
        byte[] body = GithubWebhookMocks.bytes(GithubWebhookMocks.pullRequest("opened", null));

        mockMvc.perform(delivery(WEBHOOK, "pull_request", null, body))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delivery(WEBHOOK, "pull_request", "not-a-guid", body)
                        .header("X-Hub-Signature-256", GithubWebhookMocks.sign("another secret", body)))
                .andExpect(status().isUnauthorized());

        assertThat(applicationEvents.stream(GithubPullRequestEvent.class)).isEmpty();
    }

    @Test
    void wrongSignature_answers401AndPublishesNothing() throws Exception {
        String deliveryId = newDeliveryId();
        byte[] body = GithubWebhookMocks.bytes(GithubWebhookMocks.pullRequest("opened", null));

        mockMvc.perform(delivery(WEBHOOK, "pull_request", deliveryId, body)
                        .header("X-Hub-Signature-256", GithubWebhookMocks.sign("another secret", body)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));

        assertThat(pullRequestEvents(deliveryId)).isEmpty();
    }

    @Test
    void signatureOfAnotherBody_answers401AndPublishesNothing() throws Exception {
        String deliveryId = newDeliveryId();
        byte[] signedBody = GithubWebhookMocks.bytes(GithubWebhookMocks.pullRequest("opened", null));
        byte[] sentBody = GithubWebhookMocks.bytes(GithubWebhookMocks.pullRequest("closed", "2026-11-29T10:00:00Z"));

        mockMvc.perform(delivery(WEBHOOK, "pull_request", deliveryId, sentBody)
                        .header("X-Hub-Signature-256", GithubWebhookMocks.sign(GITHUB_WEBHOOK_SECRET, signedBody)))
                .andExpect(status().isUnauthorized());

        assertThat(pullRequestEvents(deliveryId)).isEmpty();
    }

    @Test
    void missingSignature_answers401() throws Exception {
        byte[] body = GithubWebhookMocks.bytes(GithubWebhookMocks.pullRequest("opened", null));

        mockMvc.perform(delivery(WEBHOOK, "pull_request", newDeliveryId(), body))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void signedBodyAboveTheLimit_answers401() throws Exception {
        byte[] body = new byte[SecurityConstant.GITHUB_WEBHOOK_MAX_BODY_BYTES + 1];

        mockMvc.perform(signed("pull_request", newDeliveryId(), body))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void keycloakJwtWithoutSignature_answers401ThoughOtherPathsAcceptIt() throws Exception {
        Tenant tenant = newTenant();
        User owner = tenant.owner().getUser();
        // A bearer header, not a mocked security context, so each chain decodes the JWT itself or not at all.
        String jwt = "Bearer " + TestJwtDecoderConfiguration.tokenOf(owner.getKeycloakId(), owner.getEmail());
        String deliveryId = newDeliveryId();
        byte[] body = GithubWebhookMocks.bytes(GithubWebhookMocks.pullRequest("opened", null));

        mockMvc.perform(get("/kazan/boards").header("Authorization", jwt).header("X-Organization-ID", tenant.id()))
                .andExpect(status().isOk());
        mockMvc.perform(delivery(WEBHOOK, "pull_request", deliveryId, body).header("Authorization", jwt))
                .andExpect(status().isUnauthorized());

        assertThat(pullRequestEvents(deliveryId)).isEmpty();
    }

    @Test
    void agentTokenWithoutSignature_answers401ThoughOtherPathsAcceptIt() throws Exception {
        Tenant tenant = newTenant();
        String token = issueToken(tenant,
                createAgent(tenant, uniqueAgentName(), AgentFlow.ROUTINE, AgentProvider.ANTHROPIC, "KAZAN"));
        String deliveryId = newDeliveryId();
        byte[] body = GithubWebhookMocks.bytes(GithubWebhookMocks.pullRequest("opened", null));

        mockMvc.perform(get("/kazan/boards").header("Authorization", "Bearer " + token)
                        .header("X-Organization-ID", tenant.id()))
                .andExpect(status().isOk());
        mockMvc.perform(delivery(WEBHOOK, "pull_request", deliveryId, body)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());

        assertThat(pullRequestEvents(deliveryId)).isEmpty();
    }

    @Test
    void signedDeliveryOnTheAlertmanagerPath_answers401() throws Exception {
        byte[] body = GithubWebhookMocks.bytes(GithubWebhookMocks.pullRequest("opened", null));

        mockMvc.perform(delivery("/kazan/integrations/alertmanager", "pull_request", newDeliveryId(), body)
                        .header("X-Hub-Signature-256", GithubWebhookMocks.sign(GITHUB_WEBHOOK_SECRET, body)))
                .andExpect(status().isUnauthorized());
    }
}
